"""해외 회사 공식 채용 페이지 — 채용 관리 서비스(ATS)가 공개하는 공고 목록 JSON/XML 을 읽는다.

지원하는 종류 (해외설정.txt [채용 사이트] 의 '종류:주소'):
  greenhouse:XXX   https://boards-api.greenhouse.io/v1/boards/XXX/jobs?content=true   (공개 Job Board API)
  lever:XXX        https://api.lever.co/v0/postings/XXX?mode=json                     (공개 Postings API)
  ashby:XXX        https://api.ashbyhq.com/posting-api/job-board/XXX                  (공개 Job Posting API)
  personio:XXX     https://XXX.jobs.personio.de/xml                                   (공개 XML 피드)
  workday:테넌트/데이터센터/사이트   회사 채용 사이트가 쓰는 검색 JSON (검색어로 찾은 것만)
  feishu:XXX       https://XXX.jobs.feishu.cn  (중국 飞书招聘 — 채용 페이지가 쓰는 공고 검색 JSON)
  zhiye:XXX        https://XXX.zhiye.com       (중국 北森 — 채용 페이지가 쓰는 공고 목록 JSON)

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
            sector=depts, api=f"greenhouse:{slug}:{x['id']}",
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
            api=f"lever:{slug}:{x['id']}",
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
            countries=[addr] if addr else [], api=f"ashby:{slug}:{x['id']}",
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
            sector=g("department"), api=f"personio:{slug}:{jid}",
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


# ---------------------------------------------------------------- 중국
# 중국 도시 한자 → 영문 (北森 처럼 한자만 주는 곳). 모르는 도시는 한자 그대로 두고 나라는 '중국'으로.
CN_CITY = {"北京": "Beijing", "上海": "Shanghai", "深圳": "Shenzhen", "广州": "Guangzhou", "成都": "Chengdu", "杭州": "Hangzhou",
           "苏州": "Suzhou", "南京": "Nanjing", "武汉": "Wuhan", "西安": "Xi'an", "天津": "Tianjin", "重庆": "Chongqing",
           "东莞": "Dongguan", "珠海": "Zhuhai", "合肥": "Hefei", "长沙": "Changsha", "青岛": "Qingdao", "厦门": "Xiamen",
           "沈阳": "Shenyang", "哈尔滨": "Harbin", "郑州": "Zhengzhou", "济南": "Jinan", "宁波": "Ningbo", "无锡": "Wuxi",
           "绵阳": "Mianyang", "南昌": "Nanchang", "贵阳": "Guiyang", "昆明": "Kunming", "香港": "Hong Kong", "全国": "China (nationwide)"}


def _cn_city(name: str) -> str:
    """'四川省·成都市' → 'Chengdu' / '贵州省·黔东南苗族侗族自治州·黄平县' → '黄平县'"""
    parts = [p for p in (name or "").split("·") if p]
    for p in reversed(parts):
        key = re.sub(r"(市|省|县|区)$", "", p)
        if key in CN_CITY:
            return CN_CITY[key]
    return parts[-1] if parts else ""


def _cn_emp(kind: str) -> str:
    return {"全职": "정규직", "实习": "인턴", "兼职": "시간제", "外包": "계약직", "劳务": "계약직"}.get((kind or "").strip(), "")


def feishu(s: requests.Session, host: str, company: str) -> list[tuple[Job, str]]:
    """飞书招聘. host 는 'abc' (→ abc.jobs.feishu.cn) 또는 전체 주소"""
    host = host if "." in host else f"{host}.jobs.feishu.cn"
    fs = _session()     # 회사마다 따로 (CSRF 쿠키 이름이 같음)
    r = fs.post(f"https://{host}/api/v1/csrf/token", json={"portal_entrance": 1}, timeout=TIMEOUT)
    r.raise_for_status()
    token = requests.utils.unquote(fs.cookies.get("atsx-csrf-token") or "")
    head = {"x-csrf-token": token, "website-path": "index", "Referer": f"https://{host}/index"}
    out, offset = [], 0
    while offset < 3000:
        r = fs.post(f"https://{host}/api/v1/search/job/posts", headers=head, timeout=TIMEOUT, json={
            "keyword": "", "limit": 100, "offset": offset, "job_category_id_list": [], "location_code_list": [],
            "subject_id_list": [], "recruitment_id_list": [], "portal_type": 6, "portal_entrance": 1})
        r.raise_for_status()
        d = r.json().get("data") or {}
        rows = d.get("job_post_list") or []
        for x in rows:
            cities = [c.get("en_name") or c.get("name") or "" for c in x.get("city_list") or []]
            rt = x.get("recruit_type") or {}
            kind = ((rt.get("parent") or {}).get("name") or "")
            ms = x.get("publish_time")
            out.append((Job(
                source="Feishu", id=f"{host.split('.')[0]}-{x['id']}", title=(x.get("title") or "").strip(), company=company,
                url=f"https://{host}/index/position/{x['id']}/detail",
                posted=datetime.fromtimestamp(int(ms) / 1000, timezone.utc).date().isoformat() if ms else "",
                end_text="상시", location="; ".join(dict.fromkeys(c for c in cities if c)),
                emp_type=_cn_emp(rt.get("name") or ""),     # job_category 는 '智能制造' 같은 업종이라 직무 판정에 안 씀
                career="신입" if kind == "校招" else "인턴" if kind == "实习" else "",
                countries=["CN"], api=f"feishu:{host}:{x['id']}",
            ), "\n".join(v for v in (x.get("description"), x.get("requirement")) if v)))
        offset += 100
        if not rows or offset >= (d.get("count") or 0):
            break
        time.sleep(DELAY)
    return out


def zhiye(s: requests.Session, org: str, company: str) -> list[tuple[Job, str]]:
    """北森 (XXX.zhiye.com) 사회·학교 채용 공고"""
    out, page = [], 0
    while page < 30:
        r = s.post(f"https://{org}.zhiye.com/api/Jobad/GetJobAdPageList", timeout=TIMEOUT,
                   headers={"Referer": f"https://{org}.zhiye.com/social/jobs"},
                   json={"PageIndex": page, "PageSize": 100, "KeyWords": "", "SpecialType": 0, "PortalId": "",
                         "DisplayFields": ["Category", "Kind", "LocId", "ClassificationOne"]})
        r.raise_for_status()
        d = r.json()
        rows = d.get("Data") or []
        for x in rows:
            campus = "校园" in (x.get("Category") or "")
            out.append((Job(
                source="Beisen", id=f"{org}-{x.get('JobAdId') or x['Id']}", title=(x.get("JobAdName") or "").strip(),
                company=company, url=f"https://{org}.zhiye.com/social/detail?jobAdId={x['Id']}",
                posted=_iso(x.get("PostDate") or "").replace("0001-01-01", "") or _iso(x.get("ChangeDate") or ""),
                end=_iso(x.get("EndTime") or "").replace("0001-01-01", ""), end_text="상시",
                location="; ".join(dict.fromkeys(_cn_city(n) for n in x.get("LocNames") or [] if n)),
                emp_type=_cn_emp(x.get("Kind") or ""), sector=x.get("Category") or "",
                career="신입" if campus else "", countries=["CN"], api=f"zhiye:{org}:{x['Id']}",
            ), "\n".join(v for v in (x.get("Duty"), x.get("Require")) if v)))
        page += 1
        if not rows or page * 100 >= (d.get("Count") or 0):
            break
        time.sleep(DELAY)
    for j, _ in out:        # 마감일 없는 공고
        if j.end:
            j.end_text = ""
    return out


KINDS = {"greenhouse": greenhouse, "lever": lever, "ashby": ashby, "personio": personio, "feishu": feishu, "zhiye": zhiye}


def fetch_site(s: requests.Session, spec: str, company: str, today: date) -> list[tuple[Job, str]]:
    kind, _, arg = spec.partition(":")
    kind = kind.strip().lower()
    arg = arg.strip()
    if kind == "workday":
        return workday(s, arg, company, today)
    if kind not in KINDS:
        raise ValueError(f"모르는 채용 사이트 종류: {kind} (greenhouse·lever·ashby·personio·workday·feishu·zhiye)")
    return KINDS[kind](s, arg, company)


def label(spec: str) -> str:
    """수집 현황에 쓸 이름: 'greenhouse:abc' → 'Greenhouse'"""
    return {"greenhouse": "Greenhouse", "lever": "Lever", "ashby": "Ashby", "personio": "Personio",
            "workday": "Workday", "feishu": "飞书招聘", "zhiye": "北森"}.get(spec.partition(":")[0].strip().lower(), spec)


def session() -> requests.Session:
    return _session()


__all__ = ["fetch_site", "label", "session", "plain", "DELAY"]
