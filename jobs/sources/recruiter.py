"""마이다스 '잡플렉스'(○○.recruiter.co.kr) 채용 사이트 — KAI·현대로템·대한항공·LIG D&A 가 같은 틀을 씀.

각 회사 채용 사이트의 공고 목록 JSON (POST /app/jobnotice/list.json) 을 읽고 '접수중'만 남긴다.
robots.txt: 각 사이트 Allow: / (첨부파일·리소스만 금지).
새 회사를 더하려면 SITES 에 (채용 사이트 하위 주소, 표시할 회사명) 한 줄 추가 — 회사명은 검색설정.txt 의 기업 이름과 맞출 것.
"""
from __future__ import annotations

import time
from datetime import date, datetime, timedelta, timezone

import requests

from ..models import Job
from ._http import UA

NAME = "회사 채용 사이트"
DELAY = 0.7
SITES: list[tuple[str, str]] = [
    ("koreaaero", "한국항공우주산업"),
    ("hyundai-rotem", "현대로템"),
    ("ligdna", "LIG디펜스앤에어로스페이스"),
    ("koreanair", "대한항공"),          # 검색설정에서 '대한항공*' → 항공우주·무인기 관련 공고만 남음
]
OPEN = {"접수중", "접수예정"}
KST = timezone(timedelta(hours=9))


def _date(obj) -> str:
    if not isinstance(obj, dict) or "time" not in obj:
        return ""
    return datetime.fromtimestamp(obj["time"] / 1000, KST).date().isoformat()


def _career(*texts: str) -> str:
    t = " ".join(x or "" for x in texts)
    new, exp = "신입" in t, "경력" in t
    if new and exp:
        return "신입·경력"
    if new or exp:
        return "신입" if new else "경력"
    for k in ("계약", "인턴", "훈련생"):
        if k in t:
            return "계약직" if k == "계약" else k
    return ""


def fetch_site(s: requests.Session, sub: str, company: str) -> list[Job]:
    base = f"https://{sub}.recruiter.co.kr"
    out: list[Job] = []
    page = 1
    while True:
        r = s.post(f"{base}/app/jobnotice/list.json", data={"currentPage": page, "pageSize": 50},
                   headers={"Referer": f"{base}/career/jobs", "X-Requested-With": "XMLHttpRequest"},
                   timeout=20, allow_redirects=False)
        r.raise_for_status()
        if r.status_code != 200:
            raise RuntimeError(f"{sub}: 목록 주소가 바뀜 (HTTP {r.status_code})")
        data = r.json()
        for x in data.get("list") or []:
            if x.get("receiptState") not in OPEN:
                continue
            sn = x["jobnoticeSn"]
            cls = x.get("recruitClassName") or ""
            end = _date(x.get("applyEndDate"))
            always = end >= "2090" or x.get("recruitTypeName") == "상시" and not end
            out.append(Job(
                source=NAME, id=f"{sub}-{sn}", title=(x.get("jobnoticeName") or "").strip(), company=company,
                url=f"{base}/app/jobnotice/view?systemKindCode={x.get('systemKindCode') or 'MRS2'}&jobnoticeSn={sn}",
                posted=_date(x.get("applyStartDate")),
                end="" if end >= "2090" else end,
                end_text="상시채용" if always else ("접수예정" if x.get("receiptState") == "접수예정" else ""),
                career=_career(cls) or _career(x.get("jobnoticeName") or ""),
                sector="" if cls in ("신입", "경력", "신입/경력", "계약", "수시") else cls,
            ))
        if page >= int((data.get("pageUtil") or {}).get("lastPage") or 1) or page > 20:
            break
        page += 1
        time.sleep(DELAY)
    return out


def fetch(today: date) -> list[Job]:
    s = requests.Session()
    s.headers.update({"User-Agent": UA, "Accept-Language": "ko-KR,ko;q=0.9"})
    out: list[Job] = []
    errors: list[str] = []
    for sub, company in SITES:
        try:
            out += fetch_site(s, sub, company)
        except Exception as e:     # 한 회사 실패가 다른 회사를 막지 않도록
            errors.append(f"{company}: {e}")
        time.sleep(DELAY)
    if errors:
        if not out:
            raise RuntimeError("; ".join(errors))
        import logging
        logging.getLogger("jobs").warning("회사 채용 사이트 일부 실패: %s", "; ".join(errors))
    return out
