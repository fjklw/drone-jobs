"""잡알리오 — 공공기관 채용정보시스템 (https://job.alio.go.kr/recruit.do).

기관명·검색어로 최근 DAYS 일 사이 등록된 공고를 찾는다. 진행중인 공고만 남긴다(마감 지난 것은 main 에서 제외).
"""
from __future__ import annotations

from datetime import date, timedelta

from bs4 import BeautifulSoup

from ..models import Job
from ._http import get
from ._dates import ymd_to_iso, yymmdd_to_iso

NAME = "잡알리오"
BASE = "https://job.alio.go.kr"
DAYS = 75


def search(word: str, today: date) -> list[Job]:
    r = get(BASE + "/recruit.do", params={
        "keyword": word, "pageNo": 1, "pageSet": 100,
        "s_date": (today - timedelta(days=DAYS)).strftime("%Y.%m.%d"), "e_date": today.strftime("%Y.%m.%d"),
        "order": "REG_DATE", "sort": "DESC",
    }, delay=0.7)
    return parse(r.text)


def parse(html: str) -> list[Job]:
    s = BeautifulSoup(html, "html.parser")
    out: list[Job] = []
    for a in s.select('a[href*="recruitview.do?idx="]'):
        tr = a.find_parent("tr")
        if tr is None:
            continue
        td = [" ".join(x.get_text(" ", strip=True).split()) for x in tr.select("td")]
        # (선택칸) | 번호 | 제목 | 기관명 | 근무지 | 고용형태 | 등록일 | 마감일 D-n | 상태 → 뒤에서부터 센다
        if len(td) < 8:
            continue
        title, org, loc, emp, posted, end_cell, status = td[-7:]
        idx = a["href"].split("idx=")[-1].split("&")[0]
        end_raw = end_cell.split(" ")[0]
        if "마감" in status and "진행" not in status:
            continue
        out.append(Job(
            source=NAME, id=idx,
            title=a.get_text(" ", strip=True) or title,
            company=org,
            url=f"{BASE}/recruitview.do?idx={idx}",
            end=yymmdd_to_iso(end_raw),
            end_text=f"~{end_raw[3:].replace('.', '/')}" if len(end_raw) == 8 else end_raw,
            posted=ymd_to_iso(posted),
            location=loc,
            emp_type=emp,
        ))
    return out


def detail(job_id: str) -> str:
    """공고 상세 페이지 글자 (응시자격·전형 등). 첨부 공고문(hwp·pdf)은 읽지 않는다."""
    r = get(f"{BASE}/recruitview.do", params={"idx": job_id}, delay=1.0)
    s = BeautifulSoup(r.text, "html.parser")
    for t in s(["script", "style", "header", "footer", "nav"]):
        t.decompose()
    text = s.get_text("\n", strip=True)
    i = text.find("상세요강")                     # 앞쪽 메뉴·목록은 건너뜀
    return text[max(0, i - 1500):] if i > 0 else text
