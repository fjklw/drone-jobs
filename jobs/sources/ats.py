"""해외 회사 공식 채용 페이지 — 채용 관리 서비스(ATS)가 공개하는 공고 목록 JSON/XML 을 읽는다.

지원하는 종류 (해외설정.txt [채용 사이트] 의 '종류:주소'):
  greenhouse:XXX   https://boards-api.greenhouse.io/v1/boards/XXX/jobs?content=true   (공개 Job Board API)
  lever:XXX        https://api.lever.co/v0/postings/XXX?mode=json                     (공개 Postings API)
  ashby:XXX        https://api.ashbyhq.com/posting-api/job-board/XXX                  (공개 Job Posting API)
  personio:XXX     https://XXX.jobs.personio.de/xml                                   (공개 XML 피드)
  workday:테넌트/데이터센터/사이트   회사 채용 사이트가 쓰는 검색 JSON (검색어로 찾은 것만)

모두 회사가 채용 페이지·외부 게시용으로 공개한 주소다. 공고 본문(text)은 국적·보안인가·비자 요건을 찾는 데만 쓰고 저장하지 않는다.
"""
from __future__ import annotations

import html
import re
import time
import xml.etree.ElementTree as ET
from datetime import date, datetime, timedelta, timezone

import requests

from ..models import Job

UA = ("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
      "(KHTML, like Gecko) Chrome/130.0 Safari/537.36")
TIMEOUT = (10, 60)
DELAY = 0.6

# Workday 는 전체 목록이 수천 건이라 검색어로 찾은 것만 받는다 (그 뒤 제목으로 다시 거름)
WORKDAY_WORDS = ["drone", "UAS", "UAV", "unmanned", "eVTOL", "autonomy", "counter-UAS", "Eurodrone"]
WORKDAY_PAGES = 5     # 검색어마다 20건 × 5쪽까지

_TAG = re.compile(r"<[^>]+>")


_BLOCK = re.compile(r"</?(p|div|li|ul|ol|h[1-6]|br|tr|table|section)\b[^>]*>", re.I)


def plain(s: str) -> str:
    """HTML → 글. 문단·목록·제목 경계는 줄바꿈으로 남김 (Greenhouse 본문은 HTML 이 한 번 더 escape 돼 있음)
    — 'U.S. person' 바로 다음 제목 'Nice to Have' 를 '있으면 좋음'으로 잘못 읽지 않게"""
    s = html.unescape(html.unescape(s or ""))
    s = _TAG.sub(" ", _BLOCK.sub("\n", s))
    lines = (" ".join(line.split()) for line in s.splitlines())
    return "\n".join(line for line in lines if line)


def _iso(s: str) -> str:
    """'2026-11-13T15:41:55-05:00' → '2026-11-13'"""
    return (s or "")[:10] if re.match(r"\d{4}-\d\d-\d\d", s or "") else ""


def _session() -> requests.Session:
    s = requests.Session()
    s.headers.update({"User-Agent": UA, "Accept-Language": "en-US,en;q=0.9"})
    return s


def _emp(s: str) -> str:
    t = (s or "").lower().replace("-", "").replace(" ", "")
    if "intern" in t or "werkstudent" in t or "praktik" in t:
        return "인턴"
    if "contract" in t or "temporary" in t or "befrist" in t:
        return "계약직"
    if "parttime" in t or "teilzeit" in t:
        return "시간제"
    if "fulltime" in t or "permanent" in t or "vollzeit" in t:
        return "정규직"
    return ""


# ---------------------------------------------------------------- 종류별
def greenhouse(s: requests.Session, slug: str, company: str) -> list[tuple[Job, str]]:
    r = s.get(f"https://boards-api.greenhouse.io/v1/boards/{slug}/jobs", params={"content": "true"}, timeout=TIMEOUT)
    r.raise_for_status()
    out = []
    for x in r.json().get("jobs") or []:
        depts = " / ".join(d.get("name", "") for d in x.get("departments") or [] if d.get("name"))
        deadline = _iso(x.get("application_deadline") or "")
        out.append((Job(
            source="Greenhouse", id=f"{slug}-{x['id']}", title=(x.get("title") or "").strip(), company=company,
            url=x.get("absolute_url") or f"https://job-boards.greenhouse.io/{slug}/jobs/{x['id']}",
            posted=_iso(x.get("first_published") or x.get("updated_at") or ""),
            end=deadline, end_text="" if deadline else "상시",
            location=((x.get("location") or {}).get("name") or "").strip(),
            sector=depts,
        ), plain(x.get("content") or "")))
    return out


def lever(s: requests.Session, slug: str, company: str) -> list[tuple[Job, str]]:
    r = s.get(f"https://api.lever.co/v0/postings/{slug}", params={"mode": "json"}, timeout=TIMEOUT)
    r.raise_for_status()
    out = []
    for x in r.json():
        cat = x.get("categories") or {}
        locs = [cat.get("location") or ""] + list(cat.get("allLocations") or [])
        loc = "; ".join(dict.fromkeys(l for l in locs if l))
        text = " ".join([x.get("descriptionPlain") or "", x.get("additionalPlain") or ""] +
                        [plain(li.get("content") or "") for li in x.get("lists") or []])
        created = x.get("createdAt")
        out.append((Job(
            source="Lever", id=f"{slug}-{x['id']}", title=(x.get("text") or "").strip(), company=company,
            url=x.get("hostedUrl") or f"https://jobs.lever.co/{slug}/{x['id']}",
            posted=datetime.fromtimestamp(created / 1000, timezone.utc).date().isoformat() if created else "",
            end_text="상시", location=loc, emp_type=_emp(cat.get("commitment") or ""),
            sector=" / ".join(v for v in (cat.get("department"), cat.get("team")) if v),
            countries=[x["country"]] if x.get("country") else [],     # ISO 코드 → overseas.py 가 한글로
        ), text))
    return out


def ashby(s: requests.Session, slug: str, company: str) -> list[tuple[Job, str]]:
    r = s.get(f"https://api.ashbyhq.com/posting-api/job-board/{slug}", timeout=TIMEOUT)
    r.raise_for_status()
    out = []
    for x in r.json().get("jobs") or []:
        if x.get("isListed") is False:
            continue
        locs = [x.get("location") or ""] + [(l or {}).get("location") or "" for l in x.get("secondaryLocations") or []]
        addr = ((x.get("address") or {}).get("postalAddress") or {}).get("addressCountry") or ""
        out.append((Job(
            source="Ashby", id=f"{slug}-{x['id']}", title=(x.get("title") or "").strip(), company=company,
            url=x.get("jobUrl") or f"https://jobs.ashbyhq.com/{slug}/{x['id']}",
            posted=_iso(x.get("publishedAt") or ""), end_text="상시",
            location="; ".join(dict.fromkeys(l for l in locs if l)), emp_type=_emp(x.get("employmentType") or ""),
            sector=" / ".join(v for v in (x.get("department"), x.get("team")) if v),
            countries=[addr] if addr else [],
        ), x.get("descriptionPlain") or plain(x.get("descriptionHtml") or "")))
    return out


def personio(s: requests.Session, slug: str, company: str) -> list[tuple[Job, str]]:
    r = s.get(f"https://{slug}.jobs.personio.de/xml", timeout=TIMEOUT)
    r.raise_for_status()
    root = ET.fromstring(r.content)
    out = []
    for p in root.iter("position"):
        g = lambda k: (p.findtext(k) or "").strip()
        jid = g("id")
        offices = [g("office")] + [(o.text or "").strip() for o in p.findall("additionalOffices/office")]
        text = "\n".join(plain(d.findtext("value") or "") for d in p.iter("jobDescription"))
        out.append((Job(
            source="Personio", id=f"{slug}-{jid}", title=g("name"), company=company,
            url=f"https://{slug}.jobs.personio.de/job/{jid}",
            posted=_iso(g("createdAt")), end_text="상시",
            location="; ".join(dict.fromkeys(o for o in offices if o)),
            emp_type=_emp(f"{g('employmentType')} {g('schedule')}"),
            sector=g("department"),
        ), text))
    return out


def _posted_on(s: str, today: date) -> str:
    """Workday 'Posted Today' / 'Posted Yesterday' / 'Posted 3 Days Ago' / 'Posted 30+ Days Ago' → 날짜"""
    t = (s or "").lower()
    if "today" in t:
        return today.isoformat()
    if "yesterday" in t:
        return (today - timedelta(days=1)).isoformat()
    m = re.search(r"(\d+)\+?\s*days?", t)
    return (today - timedelta(days=int(m.group(1)))).isoformat() if m else ""


def workday(s: requests.Session, spec: str, company: str, today: date) -> list[tuple[Job, str]]:
    tenant, dc, site = spec.split("/")
    base = f"https://{tenant}.{dc}.myworkdayjobs.com"
    s.get(f"{base}/{site}", timeout=TIMEOUT)          # 쿠키 받기 (없으면 검색 요청이 거절될 때가 있음)
    seen: dict[str, tuple[Job, str]] = {}

    def search(word: str, page: int) -> dict:
        # 요청이 몰리면 429(Too Many Requests) → 기다렸다가 다시 (GitHub Actions 서버에서 자주 생김)
        for wait in (0, 10, 30, 60):
            time.sleep(wait or 2.0)
            r = s.post(f"{base}/wday/cxs/{tenant}/{site}/jobs",
                       json={"appliedFacets": {}, "limit": 20, "offset": page * 20, "searchText": word},
                       headers={"Accept": "application/json", "Content-Type": "application/json"}, timeout=TIMEOUT)
            if r.status_code != 429:
                break
        r.raise_for_status()
        return r.json()

    for word in WORKDAY_WORDS:
        for page in range(WORKDAY_PAGES):
            try:
                data = search(word, page)
            except requests.RequestException:
                if not seen:          # 하나도 못 받았으면 실패로 (→ 지난 목록 이어 받기)
                    raise
                return list(seen.values())   # 일부라도 받았으면 그만큼만

            posts = data.get("jobPostings") or []
            for x in posts:
                path = x.get("externalPath") or ""
                jid = path.rsplit("_", 1)[-1] if "_" in path else path.rsplit("/", 1)[-1]
                if not jid or jid in seen:
                    continue
                loc = x.get("locationsText") or ""
                seen[jid] = (Job(
                    source="Workday", id=f"{tenant}-{jid}", title=(x.get("title") or "").strip(), company=company,
                    url=f"{base}/{site}{path}", posted=_posted_on(x.get("postedOn") or "", today),
                    end_text="상시", location="" if re.fullmatch(r"\d+ Locations?", loc) else loc,
                ), "")
            if (page + 1) * 20 >= int(data.get("total") or 0) or not posts:
                break
    return list(seen.values())


KINDS = {"greenhouse": greenhouse, "lever": lever, "ashby": ashby, "personio": personio}


def fetch_site(s: requests.Session, spec: str, company: str, today: date) -> list[tuple[Job, str]]:
    kind, _, arg = spec.partition(":")
    kind = kind.strip().lower()
    arg = arg.strip()
    if kind == "workday":
        return workday(s, arg, company, today)
    if kind not in KINDS:
        raise ValueError(f"모르는 채용 사이트 종류: {kind} (greenhouse·lever·ashby·personio·workday)")
    return KINDS[kind](s, arg, company)


def label(spec: str) -> str:
    """수집 현황에 쓸 이름: 'greenhouse:abc' → 'Greenhouse'"""
    return {"greenhouse": "Greenhouse", "lever": "Lever", "ashby": "Ashby", "personio": "Personio",
            "workday": "Workday"}.get(spec.partition(":")[0].strip().lower(), spec)


def session() -> requests.Session:
    return _session()


__all__ = ["fetch_site", "label", "session", "plain", "DELAY"]
