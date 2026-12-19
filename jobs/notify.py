"""새 채용 공고 알림 + ☆ 공고 마감 임박 알림 (ntfy 푸시).

- 설정: 저장소 루트 prefs.json (휴대폰 웹앱이 GitHub API 로 저장. 없으면 '모든 새 공고')
    {"starred": {key: {title, company, end, url}}, "groups": ["드론"], "roles": ["SW·임베디드"], "words": ["비행제어"]}
    groups·roles·words 가 모두 비어 있으면 새 공고 전부, 하나라도 있으면 각 조건을 모두 만족하는 것만
    (같은 조건 안에서는 하나만 맞으면 됨. words 는 제목·회사명에서 찾음)
- 토픽: 환경변수 NTFY_TOPIC (없으면 아무것도 보내지 않음)
- 보낸 기록: output/notified.json  → 같은 알림을 두 번 보내지 않음

단독 실행 (docs/jobs.json 기준):
    python -m jobs.notify --dry-run     보낼 내용만 출력
    python -m jobs.notify               실제 전송 (NTFY_TOPIC 필요)
"""
from __future__ import annotations

import json
import logging
import os
import sys
from datetime import date, timedelta
from pathlib import Path

import requests

ROOT = Path(__file__).resolve().parent.parent
PREFS = ROOT / "prefs.json"
SENT = ROOT / "output" / "notified.json"
JOBS = ROOT / "docs" / "jobs.json"

REMIND_DAYS = 3          # ☆ 공고 마감 D-3 알림
MAX_LIST = 15            # 신규 알림 한 번에 나열할 최대 건수

log = logging.getLogger("jobs")


def _load(path: Path, default):
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except FileNotFoundError:
        return default
    except Exception:
        log.exception("%s 읽기 실패", path.name)
        return default


def wanted(r: dict, prefs: dict) -> bool:
    """알림 조건에 맞는 공고인지 (안드로이드 logic/NotificationPlanner.kt matches() 와 같은 규칙)"""
    groups = set(prefs.get("groups") or [])
    roles = set(prefs.get("roles") or [])
    words = [w.lower() for w in prefs.get("words") or [] if w.strip()]
    if groups and not groups & set(r.get("groups", [])):
        return False
    if roles and not roles & set(r.get("roles", [])):
        return False
    if words:
        text = f"{r['title']} {r['company']}".lower()
        if not any(w in text for w in words):
            return False
    return True


def _deadline(r: dict) -> str:
    if r.get("end"):
        d = date.fromisoformat(r["end"])
        return f"~{d.month}/{d.day}"
    return r.get("endText") or "상시"


def build(rows: list[dict], prefs: dict, sent: dict, today: date) -> list[tuple[list[str], dict]]:
    """보낼 메시지 목록 [([기록키...], ntfy 메시지)]. 이미 보낸 것은 제외."""
    by_key = {r["key"]: r for r in rows}
    out: list[tuple[list[str], dict]] = []

    # 1) ☆ 마감 임박 (D-3 ~ 당일 사이 한 번)
    for key, snap in (prefs.get("starred") or {}).items():
        r = by_key.get(key) or snap
        if not r.get("end"):
            continue
        left = (date.fromisoformat(r["end"]) - today).days
        sk = f"{key}|d{REMIND_DAYS}"
        if not (0 <= left <= REMIND_DAYS) or sk in sent:
            continue
        when = "오늘 마감" if left == 0 else f"마감 D-{left}"
        out.append(([sk], {
            "title": f"[{when}] {r['company']}",
            "message": r["title"] + ("" if key in by_key else "\n(목록에서 사라졌습니다 — 조기 마감됐을 수 있음)"),
            "click": r.get("url") or "",
            "tags": ["hourglass"],
        }))

    # 2) 새 공고
    fresh = [r for r in rows if r.get("isNew") and wanted(r, prefs) and f"{r['key']}|new" not in sent]
    if fresh:
        fresh.sort(key=lambda r: (r.get("end") or "9999"))
        lines = [f"• {r['company']} — {r['title']} ({_deadline(r)})" for r in fresh[:MAX_LIST]]
        if len(fresh) > MAX_LIST:
            lines.append(f"…외 {len(fresh) - MAX_LIST}건")
        out.append(([f"{r['key']}|new" for r in fresh], {
            "title": f"새 채용 공고 {len(fresh)}건",
            "message": "\n".join(lines),
            "click": os.environ.get("APP_URL", ""),
            "tags": ["briefcase"],
        }))
    return out


def send(topic: str, msg: dict) -> None:
    server = os.environ.get("NTFY_SERVER", "https://ntfy.sh").rstrip("/")
    body = {"topic": topic, **{k: v for k, v in msg.items() if v}}
    r = requests.post(server + "/", json=body, timeout=15)
    r.raise_for_status()


def run(rows: list[dict], today: date, dry_run: bool = False) -> int:
    """알림 전송. 보낸 건수 반환."""
    topic = os.environ.get("NTFY_TOPIC", "").strip()
    prefs = _load(PREFS, {})
    sent: dict[str, str] = _load(SENT, {})
    msgs = build(rows, prefs, sent, today)
    if not msgs:
        log.info("알림: 보낼 것 없음 (☆ %d개)", len(prefs.get("starred") or {}))
        return 0
    if not topic and not dry_run:
        log.info("알림: NTFY_TOPIC 이 없어 %d건 전송 생략", len(msgs))
        return 0

    n = 0
    for sks, msg in msgs:
        if dry_run:
            print(f"--- {msg['title']}\n{msg['message']}\n{msg.get('click', '')}")
            continue
        try:
            send(topic, msg)
        except Exception:
            log.exception("알림 전송 실패: %s", msg["title"])
            continue
        for k in sks:
            sent[k] = today.isoformat()
        n += 1
        log.info("알림 전송: %s", msg["title"])

    if not dry_run:
        cutoff = (today - timedelta(days=60)).isoformat()
        sent = {k: v for k, v in sent.items() if v >= cutoff}
        SENT.parent.mkdir(exist_ok=True)
        SENT.write_text(json.dumps(sent, ensure_ascii=False, indent=0, sort_keys=True), encoding="utf-8")
    return n


if __name__ == "__main__":
    logging.basicConfig(level=logging.INFO, format="%(message)s")
    data = _load(JOBS, None)
    if data is None:
        sys.exit("docs/jobs.json 이 없습니다. 먼저 python -m jobs.main 을 실행하세요.")
    run(data["jobs"], date.today(), dry_run="--dry-run" in sys.argv)
