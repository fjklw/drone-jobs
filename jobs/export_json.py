"""휴대폰 웹앱(docs/)·안드로이드 앱(android/)이 읽는 데이터 파일 docs/jobs.json 생성."""
from __future__ import annotations

import json
from datetime import datetime
from pathlib import Path

from .config import Config
from .models import Job


def row(j: Job, first: str, today: str, guide: str = "") -> dict:
    return {
        "key": j.key,
        "title": j.title,
        "company": j.company,
        "url": j.url,
        "source": j.source,
        "end": j.end,                 # "" = 상시·채용시·미표시
        "endText": j.end_text,
        "posted": j.posted,
        "first": first,               # 이 수집기가 처음 본 날 ("" = 첫 수집 때부터 있던 것)
        "isNew": bool(first) and first == today,
        "lastSeen": j.last_seen or today,   # 수집처에서 마지막으로 확인한 날 (접속이 막혀 이어 받은 공고는 그 전 날짜)
        "career": j.career,
        "edu": j.edu,
        "location": j.location,
        "empType": j.emp_type,
        "groups": j.groups,
        "roles": j.roles,
        "matchedBy": j.matched_by,
        "alt": [{"source": a["source"], "url": a["url"], **({"key": a["key"]} if a.get("key") else {})} for a in j.alt],
        "guide": guide,               # 회사 지원 요령 이름 (docs/guide.json companies[].name, "" = 없음)
        # 해외 공고만 값이 있음 (국내 jobs.json 에는 넣지 않음)
        **({"countries": j.countries} if j.countries else {}),
        **({"restrict": j.restrict} if j.restrict else {}),
        **({"visa": j.visa} if j.visa else {}),
        **({"api": j.api} if j.api else {}),
    }


def write(jobs: list[Job], first: dict[str, str], status: dict[str, str], now: datetime,
          path: Path, cfg: Config, guides: dict[str, str] | None = None, compact: bool = False) -> Path:
    """compact=True: 빈 값("", [], false)은 빼고 씀 (해외 목록처럼 건수가 많을 때 파일 크기를 줄임. 앱은 빠진 값을 기본값으로 읽음)"""
    guides = guides or {}
    today = now.date().isoformat()
    data = {
        "schema": 1,   # 안드로이드 앱이 읽는 형식 번호. 필드는 추가만 하고, 지우거나 뜻을 바꿀 땐 올릴 것
        "updated": now.strftime("%Y-%m-%d %H:%M"),
        "today": today,
        "groups": cfg.group_names,
        "roles": cfg.role_names,
        "status": status,
        "jobs": [_compact(r) if compact else r
                 for r in (row(j, first.get(j.key, ""), today, guides.get(j.key, "")) for j in jobs)],
    }
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    return path


_KEEP = {"key", "title", "company"}


def _compact(r: dict) -> dict:
    return {k: v for k, v in r.items() if k in _KEEP or v not in ("", [], False, None)}
