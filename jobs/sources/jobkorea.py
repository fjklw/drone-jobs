"""잡코리아 검색 결과 (https://www.jobkorea.co.kr/Search/?stext=…&tabType=recruit).

화면 카드(지역·경력 문구)와 페이지에 함께 들어 있는 데이터(JSON: 마감일·등록일·회사명)를 공고 번호로 합친다.
robots.txt 상 /Search/ 는 일반 수집기에 허용.
"""
from __future__ import annotations

import re
from datetime import date

from bs4 import BeautifulSoup

from ..models import Job
from ._http import get

NAME = "잡코리아"
BASE = "https://www.jobkorea.co.kr"
PAGES = 2          # 검색어당 쪽 수 (20건씩, 관련도순)
CAREER = {"1": "신입", "2": "경력", "3": "신입·경력", "4": "경력무관"}


def search(word: str, today: date, pages: int = PAGES) -> list[Job]:
    out: list[Job] = []
    seen: set[str] = set()
    for page in range(1, pages + 1):
        r = get(BASE + "/Search/", params={"stext": word, "tabType": "recruit", "Page_No": page}, delay=0.7)
        got = [j for j in parse(r.text) if j.id not in seen]
        seen |= {j.id for j in got}
        out += got
        if len(got) < 20:
            break
    return out


def _unescape(s: str) -> str:
    s = s.replace('\\"', '"').replace("\\\\", "\\")
    return re.sub(r"\\u([0-9a-fA-F]{4})", lambda m: chr(int(m.group(1), 16)), s)


def _cards(html: str) -> dict[str, dict]:
    """화면 카드: 공고번호 → {location, field, career}"""
    s = BeautifulSoup(html, "html.parser")
    out: dict[str, dict] = {}
    for c in s.select('[data-sentry-component="CardJob"]'):
        a = c.select_one('a[href*="GI_Read/"]')
        m = re.search(r"GI_Read/(\d+)", a["href"]) if a else None
        if not m:
            continue
        info = [x.get_text(" ", strip=True) for x in c.select("span.text-typo-b4-14")]
        car = c.select_one("span.text-typo-c1-13")
        out[m.group(1)] = {
            "location": info[0] if info else "",
            "field": info[1] if len(info) > 1 else "",
            "career": car.get_text(" ", strip=True) if car else "",
            "title": (c.select_one("span.font-semibold") or a).get_text(" ", strip=True),
            "company": (c.select_one("span.text-typo-b2-16") or a).get_text(" ", strip=True),
        }
    return out


def parse(html: str) -> list[Job]:
    cards = _cards(html)
    data = _unescape(html)
    out: list[Job] = []
    for chunk in re.split(r'(?=\{"id":"\d+","legacyJobNo")', data)[1:]:
        def g(k: str) -> str:
            m = re.search(rf'"{k}":"([^"]*)"', chunk)
            return m.group(1) if m else ""
        jid = g("id")
        if jid not in cards:          # 화면에 보이는 검색 결과만 (광고·추천 데이터 제외)
            continue
        card = cards[jid]
        ap = re.search(r'"applicationPeriod":\{"start":"([^"]*)","end":"([^"]*)"', chunk)
        end_raw = ap.group(2)[:10] if ap else ""
        always = end_raw >= "2060"            # 상시채용은 2070-01-01 로 들어 있음
        industry = g("jobClassificationOrIndustry").strip(",").replace(",", ", ")
        out.append(Job(
            source=NAME, id=jid,
            title=g("title") or card["title"],
            company=g("companyName") or g("postingCompanyName") or card["company"],
            url=f"{BASE}/Recruit/GI_Read/{jid}",
            end="" if always else end_raw,
            end_text="상시채용" if always else (f"~{int(end_raw[5:7])}/{int(end_raw[8:10])}" if end_raw else ""),
            posted=g("createdAt")[:10],
            location=card["location"],
            career=card["career"] or CAREER.get(g("careerType"), ""),
            sector=industry or card["field"],
        ))
    # 데이터 형식이 바뀌어 JSON 을 못 읽으면 카드만으로 (마감일 없이)
    if not out and cards:
        for jid, c in cards.items():
            out.append(Job(source=NAME, id=jid, title=c["title"], company=c["company"],
                           url=f"{BASE}/Recruit/GI_Read/{jid}", location=c["location"],
                           career=c["career"], sector=c["field"]))
    return out
