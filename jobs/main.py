"""드론·방산 채용 공고 수집 → 앱 데이터(docs/jobs.json)·엑셀 → 알림.

실행: run.bat  (또는 .venv\\Scripts\\python -m jobs.main)
설정: 검색설정.txt (검색어·기업·공공기관·직무 분류)
"""
from __future__ import annotations

import importlib
import json
import logging
import sys
from datetime import date, datetime, timedelta
from pathlib import Path

from . import config as cfgmod
from . import advise, export_json, export_xlsx, guide, notify
from .models import Job, norm_company, norm_title
from .sources import alio, jobkorea, saramin

import requests

ROOT = Path(__file__).resolve().parent.parent
SETTINGS = ROOT / "검색설정.txt"
OUT = ROOT / "output"
LOGS = ROOT / "logs"
SEEN = OUT / "seen.json"                # 공고별 처음 본 날 ('신규' 판정)
APP_DATA = ROOT / "docs" / "jobs.json"  # 휴대폰 앱 데이터
GUIDE_DIR = ROOT / "지원요령"             # 지원 요령집 원본 (마크다운)
GUIDE_DATA = ROOT / "docs" / "guide.json"
ADVICE_DATA = ROOT / "docs" / "advice.json"  # 공고별 AI 준비 포인트

# 회사 채용 홈페이지 수집기 (sources/ 의 모듈명). fetch(today) -> list[Job]
COMPANY_SOURCES: list[str] = ["hanwha", "recruiter"]
# 같은 공고가 여러 곳에 있으면 앞쪽 수집처의 것을 대표로 (회사 홈페이지 > 공공기관 > 사람인 > 잡코리아)
PRIORITY = ["회사", alio.NAME, saramin.NAME, jobkorea.NAME]
KEEP_SEEN_DAYS = 120
DOWN_AFTER = 3   # 같은 수집처가 연달아 이만큼 접속되지 않으면 그날은 나머지 검색을 건너뜀
CARRY_DAYS = 7   # 접속이 막힌 수집처의 공고를 지난 목록에서 이어 받는 최대 일수 (그 뒤로는 확인할 길이 없어 뺌)

log = logging.getLogger("jobs")


def setup_logging() -> None:
    LOGS.mkdir(exist_ok=True)
    fmt = logging.Formatter("%(asctime)s [%(levelname)s] %(message)s", "%H:%M:%S")
    fh = logging.FileHandler(LOGS / f"run_{date.today():%Y%m%d}.log", encoding="utf-8")
    fh.setFormatter(fmt)
    log.setLevel(logging.INFO)
    log.handlers[:] = [fh]
    if sys.stdout is not None:  # pythonw(창 없는 자동 실행)에서는 콘솔이 없음
        sh = logging.StreamHandler(sys.stdout)
        sh.setFormatter(fmt)
        log.addHandler(sh)
    for f in LOGS.glob("run_*.log"):
        try:
            if datetime.strptime(f.stem[4:], "%Y%m%d").date() < date.today() - timedelta(days=60):
                f.unlink()
        except ValueError:
            pass


# ---------------------------------------------------------------- 수집
class Tally:
    """수집처별 건수·실패 기록 → 앱 하단 '수집 현황'"""

    def __init__(self) -> None:
        self.n: dict[str, int] = {}
        self.fail: dict[str, list[str]] = {}
        self.streak: dict[str, int] = {}     # 연속 접속 실패 횟수
        self.down: set[str] = set()          # 접속이 안 돼 건너뛴 수집처
        self.skipped: dict[str, int] = {}    # 건너뛴 검색 수
        self.carried: dict[str, int] = {}    # 지난 목록에서 이어 받은 공고 수

    def ok(self, src: str, k: int) -> None:
        self.n[src] = self.n.get(src, 0) + k

    def bad(self, src: str, what: str, e: Exception) -> None:
        self.fail.setdefault(src, []).append(f"{what}({type(e).__name__})")
        self.n.setdefault(src, 0)

    def status(self, kept: dict[str, int]) -> dict[str, str]:
        out = {}
        for src in self.n:
            s = f"공고 {kept.get(src, 0)}건 (검색 결과 {self.n[src]}건)"
            if src in self.down:
                s += f" · 접속 안 됨 → 검색 {self.skipped.get(src, 0)}개 건너뜀"
                if self.carried.get(src):
                    s += f", 지난 목록 {self.carried[src]}건 유지"
            elif src in self.fail:
                f = self.fail[src]
                s += f" · 실패 {len(f)}: {', '.join(f[:3])}{' …' if len(f) > 3 else ''}"
                if self.carried.get(src):
                    s += f" · 지난 목록 {self.carried[src]}건 유지"
            out[src] = s
        return out


def collect(cfg: cfgmod.Config, today: date, tally: Tally) -> list[tuple[Job, bool]]:
    """(공고, 공공기관 여부) 목록. 검색 결과 그대로라 중복이 많다."""
    raw: list[tuple[Job, bool]] = []

    def run(src: str, what: str, fn, public: bool = False) -> None:
        if src in tally.down:
            tally.skipped[src] = tally.skipped.get(src, 0) + 1
            return
        try:
            got = fn()
        except Exception as e:  # 한 검색 실패가 전체를 막지 않도록
            tally.bad(src, what, e)
            log.warning("%s '%s' 실패: %s", src, what, str(e)[:200])
            if isinstance(e, (requests.ConnectionError, requests.Timeout)):
                tally.streak[src] = tally.streak.get(src, 0) + 1
                if tally.streak[src] >= DOWN_AFTER:
                    tally.down.add(src)
                    log.warning("%s: %d번 연달아 접속되지 않아 오늘은 나머지 검색을 건너뜀", src, DOWN_AFTER)
            return
        tally.streak[src] = 0
        tally.ok(src, len(got))
        raw.extend((j, public) for j in got)

    words = cfg.search_words
    names = [c.name for c in cfg.companies]
    log.info("검색어 %d개, 기업 %d곳, 공공기관 %d곳", len(words), len(names), len(cfg.orgs))
    for w in words:
        run(saramin.NAME, w, lambda: saramin.search(w, today))
        run(jobkorea.NAME, w, lambda: jobkorea.search(w, today))
    for n in names:
        run(saramin.NAME, n, lambda: saramin.search(n, today, pages=1))
        run(jobkorea.NAME, n, lambda: jobkorea.search(n, today, pages=1))
    for o in dict.fromkeys(cfg.orgs + cfg.org_words):
        run(alio.NAME, o, lambda: alio.search(o, today), public=True)
    for mod_name in COMPANY_SOURCES:
        try:
            mod = importlib.import_module(f".sources.{mod_name}", __package__)
        except Exception as e:
            tally.bad(mod_name, "불러오기", e)
            log.exception("%s 수집기 불러오기 실패", mod_name)
            continue
        run(mod.NAME, "목록", lambda: mod.fetch(today))
    for src, k in tally.n.items():
        note = (f" (접속 안 됨, {tally.skipped.get(src, 0)}개 건너뜀)" if src in tally.down
                else f" (실패 {len(tally.fail[src])})" if src in tally.fail else "")
        log.info("%-10s 검색 결과 %d건%s", src, k, note)
    return raw


def carry_over(jobs: list[Job], tally: Tally, today: date, app_data: Path | None = None) -> list[Job]:
    """접속이 안 된 수집처의 공고는 지난 목록(docs/jobs.json)에서 이어 받는다 — 하루 막혔다고 목록에서 사라지지 않도록.
    app_data: 지난 목록 파일 (해외 수집은 docs/jobs-global.json)"""
    # 연달아 접속 실패로 건너뛴 곳 + 요청이 한 번뿐인 회사 사이트처럼 전부 실패해 0건인 곳
    down = tally.down | {s for s in tally.fail if tally.n.get(s, 0) == 0}
    if not down:
        return jobs
    try:
        data = json.loads((app_data or APP_DATA).read_text(encoding="utf-8"))
        prev, prev_day = data["jobs"], data.get("today", "")
    except (FileNotFoundError, ValueError, KeyError):
        return jobs
    t = today.isoformat()
    oldest = (today - timedelta(days=CARRY_DAYS)).isoformat()
    have = {j.key for j in jobs} | {a.get("key", "") for j in jobs for a in j.alt}
    by_name = {(norm_company(j.company), norm_title(j.title)): j for j in jobs}
    for r in prev:
        if r["source"] not in down or r["key"] in have or (r.get("end") and r["end"] < t):
            continue
        last = r.get("lastSeen") or prev_day
        if last < oldest:
            continue
        k = (norm_company(r["company"]), norm_title(r["title"]))
        if k in by_name:       # 다른 수집처에서 같은 공고를 받았으면 링크만 붙임
            by_name[k].alt.append({"source": r["source"], "url": r["url"], "key": r["key"]})
            continue
        src, _, jid = r["key"].partition(":")
        j = Job(source=src, id=jid, title=r["title"], company=r["company"], url=r["url"],
                end=r.get("end", ""), end_text=r.get("endText", ""), posted=r.get("posted", ""),
                career=r.get("career", ""), edu=r.get("edu", ""), location=r.get("location", ""),
                emp_type=r.get("empType", ""), matched_by=r.get("matchedBy", ""),
                groups=r.get("groups", []), roles=r.get("roles", []),
                alt=[dict(a) for a in r.get("alt", [])], last_seen=last,
                countries=r.get("countries", []), restrict=r.get("restrict", ""), visa=r.get("visa", ""),
                api=r.get("api", ""))
        jobs.append(j)
        by_name[k] = j
        tally.carried[src] = tally.carried.get(src, 0) + 1
    for src, k in tally.carried.items():
        log.info("%s: 지난 목록에서 %d건 이어 받음", src, k)
    jobs.sort(key=lambda j: (j.posted or "0000"), reverse=True)
    return jobs


# ---------------------------------------------------------------- 정리
def _rank(j: Job) -> int:
    return PRIORITY.index(j.source) if j.source in PRIORITY else 0   # 그 밖의 이름 = 회사 홈페이지


def tidy(raw: list[tuple[Job, bool]], cfg: cfgmod.Config, today: date) -> list[Job]:
    t = today.isoformat()
    by_key: dict[str, Job] = {}
    for j, public in raw:
        j.title = " ".join(j.title.split())
        j.company = " ".join(j.company.split())
        if not j.title or (j.end and j.end < t):
            continue
        if j.key in by_key or not cfg.classify(j, public=public):
            continue
        by_key[j.key] = j

    # 수집처가 달라도 회사·제목이 같으면 한 공고로
    merged: dict[tuple[str, str], Job] = {}
    for j in sorted(by_key.values(), key=_rank):
        k = (norm_company(j.company), norm_title(j.title))
        cur = merged.get(k)
        if cur is None:
            merged[k] = j
            continue
        cur.alt.append({"source": j.source, "url": j.url, "key": j.key})
        cur.end = cur.end or j.end
        cur.end_text = cur.end_text or j.end_text
        cur.posted = cur.posted or j.posted
        for f in ("career", "edu", "location", "emp_type"):
            if not getattr(cur, f):
                setattr(cur, f, getattr(j, f))
        cur.groups = list(dict.fromkeys(cur.groups + j.groups))
        cur.roles = [r for r in dict.fromkeys(cur.roles + j.roles) if r != "기타"] or ["기타"]
    jobs = list(merged.values())
    jobs.sort(key=lambda j: (j.posted or "0000"), reverse=True)
    return jobs


def mark_new(jobs: list[Job], today: date, seen_path: Path | None = None) -> dict[str, str]:
    """처음 본 날 기록. 반환: 공고 key → 처음 본 날. 첫 실행은 전부 '오늘 이전'으로 보아 신규 폭탄을 막는다.
    seen_path: 기록 파일 (해외 수집은 output/seen-global.json)"""
    t = today.isoformat()
    seen_file = seen_path or SEEN
    try:
        seen: dict[str, str] = json.loads(seen_file.read_text(encoding="utf-8"))
        first_run = False
    except FileNotFoundError:
        seen, first_run = {}, True
    except Exception:
        log.exception("seen.json 읽기 실패 — 새로 만듦")
        seen, first_run = {}, True
    seed = (today - timedelta(days=1)).isoformat()
    if first_run:
        log.info("첫 실행: 지금 있는 공고는 '신규'로 표시하지 않고 알림도 보내지 않음")
    first: dict[str, str] = {}
    listed: set[str] = set()
    for j in jobs:
        keys = [j.key] + [a["key"] for a in j.alt if a.get("key")]   # 지난 목록에서 이어 받은 링크는 key 가 없을 수 있음
        listed.update(keys)
        known = [seen[k] for k in keys if k in seen]
        # 첫 실행에서 본 것은 '어제 이전부터 있던 것'으로 기록 → 같은 날 다시 돌려도 신규로 잡히지 않음
        d = min(known) if known else (seed if first_run else t)
        first[j.key] = "" if first_run else d     # 첫 실행: 날짜를 모르므로 비워 둠 (신규 아님)
        for k in keys:
            seen[k] = min(seen.get(k, d), d)
    cutoff = (today - timedelta(days=KEEP_SEEN_DAYS)).isoformat()
    # 지금 목록에 있는 것은 계속 기억하고, 목록에서 빠진 것은 날짜가 지나면 잊는다
    # (수집이 하루 실패해 잠깐 빠졌다 돌아와도 다시 '신규'가 되지 않도록 바로 지우지 않음)
    keep = {k: v for k, v in seen.items() if k in listed or v >= cutoff}
    seen_file.parent.mkdir(exist_ok=True)
    seen_file.write_text(json.dumps(keep, ensure_ascii=False, indent=0, sort_keys=True), encoding="utf-8")
    return first


def needs_retry(today: date) -> bool:
    """오후 재시도용: 오늘 수집이 아직 없거나, 접속이 막혀 지난 목록으로 버틴 수집처가 있으면 True"""
    try:
        d = json.loads(APP_DATA.read_text(encoding="utf-8"))
    except Exception:
        return True
    if not str(d.get("updated", "")).startswith(today.isoformat()):
        return True
    return any("접속 안 됨" in str(v) or "지난 목록" in str(v)
               for k, v in (d.get("status") or {}).items() if k != "AI 분석")


def main() -> int:
    setup_logging()
    OUT.mkdir(exist_ok=True)
    today = date.today()
    if "--retry" in sys.argv and not needs_retry(today):
        log.info("오늘 수집에서 막힌 수집처가 없어 다시 돌리지 않음")
        return 0
    cfg = cfgmod.load(SETTINGS)
    log.info("수집 시작 %s", today)

    tally = Tally()
    raw = collect(cfg, today, tally)
    jobs = carry_over(tidy(raw, cfg, today), tally, today)
    first = mark_new(jobs, today)
    new = [j for j in jobs if first[j.key] == today.isoformat()]
    kept: dict[str, int] = {}
    for j in jobs:
        for s in {j.source, *(a["source"] for a in j.alt)}:
            kept[s] = kept.get(s, 0) + 1
    status = tally.status(kept)
    g = guide.load(GUIDE_DIR)
    guide.write(g, GUIDE_DATA)
    try:  # AI 분석 실패가 수집 결과 저장을 막지 않도록
        status["AI 분석"] = advise.run(jobs, first, today, ADVICE_DATA)
    except Exception as e:
        log.exception("AI 분석 실패")
        status["AI 분석"] = f"오류 ({type(e).__name__})"
    log.info("정리 완료: 공고 %d건 (신규 %d건)", len(jobs), len(new))
    log.info("분야별: %s", ", ".join(f"{g} {sum(g in j.groups for j in jobs)}" for g in cfg.group_names))

    now = datetime.now()
    app = export_json.write(jobs, first, status, now, APP_DATA, cfg, guide.tag(jobs, g))
    log.info("저장: %s", app)
    try:
        log.info("저장: %s", export_xlsx.write(jobs, first, status, now, OUT / "채용공고.xlsx", today))
    except PermissionError:
        log.warning("엑셀 파일이 열려 있어 저장하지 못함")
    try:  # 알림 실패가 수집 결과 저장을 막지 않도록
        notify.run(json.loads(app.read_text(encoding="utf-8"))["jobs"], today)
    except Exception:
        log.exception("알림 처리 실패")

    total_fail = sum(len(v) for v in tally.fail.values())
    if total_fail:
        log.warning("실패한 검색 %d건", total_fail)
    return 0 if jobs else 1


if __name__ == "__main__":
    sys.exit(main())
