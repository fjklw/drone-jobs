"""한화그룹 채용 '한화인' (www.hanwhain.com) — 방산 계열사만.

화면은 Vue 앱이고, 목록은 hwadm.hanwhain.com 의 JSON API 에서 받는다 (접수 중인 공고만 돌려줌).
공고마다 상세를 한 번 더 받아 신입/경력·근무지·직무를 채운다.
"""
from __future__ import annotations

import re
import time
from datetime import date

import requests

from ..models import Job
from ._http import UA

NAME = "한화"
API = "https://hwadm.hanwhain.com/new-backend/portal"
DETAIL_URL = "https://www.hanwhain.com/portal/apply/recruit/detail?rtSeq={}"
DELAY = 0.7


def _keep(aff: str) -> str | None:
    """방산 계열사면 표시할 회사명, 아니면 None. (한화시스템/ICT 는 IT 인재풀이라 제외)"""
    if "에어로스페이스" in aff:
        return "한화에어로스페이스"
    if "한화오션" in aff:
        return "한화오션"
    if "글로벌부문" in aff:
        return "㈜한화 글로벌부문"
    if aff.startswith("한화시스템") and "ICT" not in aff.upper():
        return "한화시스템"
    return None


def _date(s: str) -> str:
    m = re.match(r"(\d{4})\.(\d{2})\.(\d{2})", s or "")
    return f"{m.group(1)}-{m.group(2)}-{m.group(3)}" if m else ""


def _join(items, limit: int = 3) -> str:
    out: list[str] = []
    for it in items:
        it = " ".join((it or "").split())
        if it and it not in out:
            out.append(it)
    return " / ".join(out[:limit]) + (f" 외 {len(out) - limit}" if len(out) > limit else "")


def fetch(today: date) -> list[Job]:
    s = requests.Session()
    s.headers.update({"User-Agent": UA, "Accept": "application/json, text/plain, */*",
                      "Origin": "https://www.hanwhain.com", "Referer": "https://www.hanwhain.com/"})
    rows, page = [], 0
    while True:
        r = s.post(API + "/api/rcRecruit/search-rcrt", timeout=30, json={
            "langCd": "ko", "searchText": "", "sdSeqList": None, "rtNrcrtYn": "", "rtCarrYn": "",
            "rtIntnYn": "", "rtPermanentWorkYn": "", "rtTempWorkYn": "", "djSeqList": None,
            "rjSeqList": None, "page": page, "size": 100})
        r.raise_for_status()
        data = r.json()["data"]
        rows += data.get("list") or []
        if not data.get("hasNext") or page > 20:
            break
        page += 1
        time.sleep(DELAY)

    out: list[Job] = []
    for x in rows:
        comp = _keep(x.get("sdNm") or "")
        if not comp:
            continue
        seq = x["rtSeq"]
        end = _date(x.get("rtAcptEndDttm"))
        j = Job(source=NAME, id=str(seq), title=(x.get("rtNm") or "").strip(), company=comp,
                url=DETAIL_URL.format(seq), posted=_date(x.get("rtAcptStrtDttm")),
                end="" if end >= "2029" else end,            # 인재풀은 2029-12-31 같은 먼 날짜
                end_text="상시채용" if end >= "2029" else "",
                sector=", ".join(t.get("rttgNm", "").lstrip("#") for t in x.get("tagList") or []))
        time.sleep(DELAY)
        try:
            d = s.post(API + "/api/rcRecruit/get-rcrt", timeout=30,
                       json={"rtSeq": seq, "hidnKey": None, "langCd": "ko"}).json()["data"]["item"]
            j.career = "·".join(n for k, n in (("rtNrcrtYn", "신입"), ("rtCarrYn", "경력"), ("rtIntnYn", "인턴"))
                                if d.get(k) == "Y")
            units = d.get("unitDt") or []
            j.sector = _join((u.get("ruNm") for u in units), 6) or j.sector
            j.location = _join(u.get("ruWorkpl") for u in units)
        except Exception:
            pass   # 상세가 안 돼도 목록 정보로 충분
        out.append(j)
    return out


def _plain(html: str) -> str:
    t = re.sub(r"<br\s*/?>|</p>|</li>|</div>", "\n", html or "", flags=re.I)
    t = re.sub(r"<[^>]+>", " ", t).replace("&nbsp;", " ").replace("&gt;", ">").replace("&lt;", "<").replace("&amp;", "&")
    return "\n".join(" ".join(x.split()) for x in t.splitlines() if x.strip())


def detail(job_id: str) -> str:
    """모집 단위별 직무·자격·우대 + 전형 절차 (AI 분석용, 저장하지 않음)"""
    time.sleep(DELAY)
    r = requests.post(API + "/api/rcRecruit/get-rcrt", timeout=30,
                      headers={"User-Agent": UA, "Origin": "https://www.hanwhain.com",
                               "Referer": "https://www.hanwhain.com/"},
                      json={"rtSeq": int(job_id), "hidnKey": None, "langCd": "ko"})
    r.raise_for_status()
    d = r.json()["data"]["item"]
    parts = []
    for u in d.get("unitDt") or []:
        parts.append(f"[모집 단위] {u.get('ruNm') or ''} / 근무지 {u.get('ruWorkpl') or ''}")
        parts.append(_plain(u.get("ruDtlJob") or ""))
    if d.get("rtMdeCont"):                    # 공고 본문 (이미지뿐이면 빈 글자)
        parts.append(_plain(d["rtMdeCont"]))
    if d.get("rtExmProc"):
        parts.append("[전형 절차]\n" + _plain(d["rtExmProc"]))
    if d.get("rtEct"):
        parts.append("[유의사항]\n" + _plain(d["rtEct"])[:800])
    return "\n".join(p for p in parts if p.strip())
