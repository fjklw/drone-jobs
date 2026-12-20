"""사람인 검색 결과 (https://www.saramin.co.kr/zf_user/search/recruit).

검색어마다 최신 등록순 40건씩 최대 PAGES 쪽을 읽는다. robots.txt 상 검색·relay 보기 주소는 허용.
"""
from __future__ import annotations

import re
from datetime import date

from bs4 import BeautifulSoup

from ..models import Job
from ._http import get
from ._dates import md_to_iso, yymmdd_to_iso

NAME = "사람인"
BASE = "https://www.saramin.co.kr"
PAGES = 2          # 검색어당 최대 쪽 수 (최신순 40건씩)


def search(word: str, today: date, pages: int = PAGES) -> list[Job]:
    out: list[Job] = []
    for page in range(1, pages + 1):
        r = get(BASE + "/zf_user/search/recruit", params={
            "searchType": "search", "searchword": word, "recruitPage": page,
            "recruitPageCount": 40, "recruitSort": "reg_dt",
        }, delay=0.7)
        got = parse(r.text, today)
        out += got
        if len(got) < 40:
            break
    return out


def parse(html: str, today: date) -> list[Job]:
    s = BeautifulSoup(html, "html.parser")
    out: list[Job] = []
    for it in s.select("div.item_recruit"):
        rid = it.get("value") or ""
        a = it.select_one(".job_tit a")
        corp = it.select_one(".corp_name a") or it.select_one(".corp_name")
        if not (rid and a and corp):
            continue
        cond = [x.get_text(" ", strip=True) for x in it.select(".job_condition span")]
        date_el = it.select_one(".job_date .date")
        end_text = date_el.get_text(" ", strip=True) if date_el else ""
        sector = it.select_one(".job_sector")
        sector_text = sector.get_text(" ", strip=True) if sector else ""
        posted = ""
        m = re.search(r"(?:등록일|수정일)\s*(\d{2}/\d{2}/\d{2})", sector_text)
        if m:
            posted = yymmdd_to_iso(m.group(1))
        sector_text = re.sub(r"(등록일|수정일)\s*\d{2}/\d{2}/\d{2}", "", sector_text).strip(" ,")
        end = ""
        m = re.search(r"~\s*(\d{1,2})/(\d{1,2})", end_text)
        if m:
            end = md_to_iso(int(m.group(1)), int(m.group(2)), today)
        elif "오늘마감" in end_text:
            end = today.isoformat()
        elif "내일마감" in end_text:
            end = date.fromordinal(today.toordinal() + 1).isoformat()
        out.append(Job(
            source=NAME, id=rid,
            title=(a.get("title") or a.get_text(" ", strip=True)).strip(),
            company=corp.get_text(" ", strip=True),
            url=f"{BASE}/zf_user/jobs/relay/view?rec_idx={rid}",
            end=end, end_text=end_text.replace("~ ", "~"),
            posted=posted,
            location=cond[0] if len(cond) > 0 else "",
            career=cond[1] if len(cond) > 1 else "",
            edu=cond[2] if len(cond) > 2 else "",
            emp_type=cond[3] if len(cond) > 3 else "",
            sector=sector_text,
        ))
    return out


def detail(job_id: str) -> str:
    """공고 상세 본문 글자 (AI 분석용, 저장하지 않음). 이미지로만 된 공고는 거의 빈 문자열."""
    r = get(BASE + "/zf_user/jobs/relay/view-detail", params={"rec_idx": job_id, "rec_seq": 0}, delay=1.0)
    s = BeautifulSoup(r.text, "html.parser")
    for t in s(["script", "style"]):
        t.decompose()
    return s.get_text("\n", strip=True)
