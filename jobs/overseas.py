"""해외 드론·방산·항공우주 채용 공고 수집 → docs/jobs-global.json (앱 '해외' 탭)·output/해외채용공고.xlsx

실행: python -m jobs.overseas      (GitHub Actions 는 국내 수집 뒤에 이어서 돌림)
설정: 해외설정.txt (회사 채용 페이지·분야·제외·직무)

국내 수집(jobs/main.py)과 같은 틀(분류·신규 판정·접속 실패 시 지난 목록 이어 받기)을 쓰고,
해외 공고에만 있는 것 — 근무 국가, 국적·보안인가 요건, 비자 후원 언급 — 을 더 붙인다.
"""
from __future__ import annotations

import json
import logging
import re
import sys
from datetime import date, datetime
from pathlib import Path

from . import config as cfgmod
from . import export_json, export_xlsx
from . import main as base
from .models import Job, norm_company, norm_title
from .sources import ats

ROOT = Path(__file__).resolve().parent.parent
SETTINGS = ROOT / "해외설정.txt"
APP_DATA = ROOT / "docs" / "jobs-global.json"
SEEN = ROOT / "output" / "seen-global.json"
XLSX = ROOT / "output" / "해외채용공고.xlsx"

log = logging.getLogger("jobs")


# ---------------------------------------------------------------- 근무 국가
# 한글 이름 → 위치 글에서 찾을 말 (영문 대소문자 무시, 낱말 경계). 위에서부터 차례로 모두 찾는다.
COUNTRY_WORDS: list[tuple[str, list[str]]] = [
    ("한국", ["korea", "republic of korea", "seoul", "busan", "daejeon", "pangyo"]),
    ("일본", ["japan", "tokyo", "osaka", "nagoya"]),
    ("대만", ["taiwan", "taipei", "kaohsiung"]),
    ("홍콩", ["hong kong", "香港"]),
    ("중국", ["china", "prc", "beijing", "shanghai", "shenzhen", "guangzhou", "chengdu", "hangzhou", "suzhou", "nanjing", "wuhan",
              "xi'an", "xian", "tianjin", "chongqing", "dongguan", "zhuhai", "hefei", "changsha", "qingdao", "xiamen", "shenyang",
              "harbin", "zhengzhou", "jinan", "ningbo", "wuxi", "mianyang", "nanchang", "guiyang", "kunming",
              "中国", "北京", "上海", "深圳", "广州", "成都", "杭州", "苏州", "南京", "武汉", "西安", "天津", "重庆", "东莞", "珠海"]),
    ("싱가포르", ["singapore"]),
    ("호주", ["australia", "sydney", "melbourne", "canberra", "perth", "adelaide", "brisbane", "new south wales", "victoria, australia"]),
    ("뉴질랜드", ["new zealand", "nz", "auckland", "wellington", "christchurch", "mahia", "warkworth", "waikato"]),
    ("영국", ["united kingdom", "uk", "england", "wales", "scotland", "northern ireland", "london", "bristol", "llanbedr",
              "manchester", "cambridge, uk", "oxford", "farnborough", "stevenage", "portsmouth", "belfast", "glasgow", "edinburgh"]),
    ("독일", ["germany", "deutschland", "munich", "münchen", "muenchen", "berlin", "karlsruhe", "hamburg", "weiterstadt",
              "darmstadt", "ottobrunn", "taufkirchen", "bremen", "manching", "immenstaad", "friedrichshafen", "ulm", "stuttgart",
              "frankfurt", "cologne", "köln", "dresden", "kiel", "koblenz", "aschheim", "donauwörth", "donauwoerth"]),
    ("프랑스", ["france", "paris", "toulouse", "marseille", "marignane", "pierrelatte", "elancourt", "élancourt", "bordeaux",
               "les mureaux", "saint-nazaire", "nantes", "lyon", "brest"]),
    ("스페인", ["spain", "españa", "madrid", "getafe", "sevilla", "seville", "cadiz", "cádiz", "albacete", "barcelona"]),
    ("이탈리아", ["italy", "italia", "rome", "roma", "milan", "milano", "turin", "torino"]),
    ("네덜란드", ["netherlands", "amsterdam", "rotterdam", "the hague", "delft", "eindhoven"]),
    ("벨기에", ["belgium", "brussels"]),
    ("스위스", ["switzerland", "zurich", "zürich", "lausanne", "geneva", "bern"]),
    ("오스트리아", ["austria", "vienna", "wien"]),
    ("아일랜드", ["ireland", "dublin", "cork"]),
    ("폴란드", ["poland", "warsaw", "warszawa", "krakow", "kraków", "rzeszow", "rzeszów"]),
    ("체코", ["czech", "prague"]),
    ("루마니아", ["romania", "bucharest"]),
    ("에스토니아", ["estonia", "tallinn"]),
    ("라트비아", ["latvia", "riga"]),
    ("리투아니아", ["lithuania", "vilnius"]),
    ("핀란드", ["finland", "helsinki"]),
    ("스웨덴", ["sweden", "stockholm", "linköping", "linkoping", "gothenburg"]),
    ("노르웨이", ["norway", "oslo"]),
    ("덴마크", ["denmark", "copenhagen", "odense"]),
    ("포르투갈", ["portugal", "lisbon", "lisboa", "porto"]),
    ("그리스", ["greece", "athens"]),
    ("우크라이나", ["ukraine", "kyiv", "kiev"]),
    ("이스라엘", ["israel", "tel aviv"]),
    ("아랍에미리트", ["united arab emirates", "uae", "abu dhabi", "dubai"]),
    ("사우디아라비아", ["saudi arabia", "riyadh"]),
    ("인도", ["india", "bangalore", "bengaluru", "hyderabad", "pune", "chennai"]),
    ("캐나다", ["canada", "toronto", "montreal", "montréal", "vancouver", "ottawa", "ontario", "quebec", "british columbia", "alberta"]),
    ("르완다", ["rwanda", "kigali"]),
    ("가나", ["ghana", "accra"]),
    ("나이지리아", ["nigeria", "lagos"]),
    ("케냐", ["kenya", "nairobi"]),
    ("코트디부아르", ["côte d'ivoire", "côte d’ivoire", "cote d'ivoire", "ivory coast", "abidjan"]),
    ("브라질", ["brazil", "brasil", "são paulo", "sao paulo"]),
    ("멕시코", ["mexico", "méxico"]),
    ("미국", ["united states", "usa", "u.s.", "us", "remote - us", "alabama", "alaska", "arizona", "arkansas", "california",
              "colorado", "connecticut", "delaware", "florida", "georgia", "hawaii", "idaho", "illinois", "indiana", "iowa",
              "kansas", "kentucky", "louisiana", "maine", "maryland", "massachusetts", "michigan", "minnesota", "mississippi",
              "missouri", "montana", "nebraska", "nevada", "new hampshire", "new jersey", "new mexico", "new york",
              "north carolina", "north dakota", "ohio", "oklahoma", "oregon", "pennsylvania", "rhode island",
              "south carolina", "south dakota", "tennessee", "texas", "utah", "vermont", "virginia", "washington",
              "west virginia", "wisconsin", "wyoming", "district of columbia", "san francisco", "los angeles", "seattle",
              "boston", "austin", "san diego", "costa mesa", "el segundo", "torrance", "huntsville", "san mateo",
              "palo alto", "denver", "atlanta", "chicago", "dallas", "houston", "orlando", "arlington", "fort worth"]),
]
US_STATE_CODES = set("AL AK AZ AR CA CO CT DE FL GA HI ID IL IN IA KS KY LA ME MD MA MI MN MS MO MT NE NV NH NJ NM NY NC ND OH "
                     "OK OR PA RI SC SD TN TX UT VT VA WA WV WI WY DC".split())
ISO = {"US": "미국", "GB": "영국", "UK": "영국", "DE": "독일", "FR": "프랑스", "ES": "스페인", "IT": "이탈리아", "NL": "네덜란드",
       "BE": "벨기에", "CH": "스위스", "AT": "오스트리아", "IE": "아일랜드", "PL": "폴란드", "CZ": "체코", "RO": "루마니아",
       "EE": "에스토니아", "LV": "라트비아", "LT": "리투아니아", "FI": "핀란드", "SE": "스웨덴", "NO": "노르웨이", "DK": "덴마크",
       "PT": "포르투갈", "GR": "그리스", "UA": "우크라이나", "IL": "이스라엘", "AE": "아랍에미리트", "SA": "사우디아라비아",
       "IN": "인도", "CA": "캐나다", "AU": "호주", "NZ": "뉴질랜드", "JP": "일본", "KR": "한국", "TW": "대만", "CN": "중국", "HK": "홍콩", "SG": "싱가포르",
       "RW": "르완다", "GH": "가나", "NG": "나이지리아", "KE": "케냐", "CI": "코트디부아르", "BR": "브라질", "MX": "멕시코"}
_BY_NAME = {w: name for name, words in COUNTRY_WORDS for w in words}
# 긴 말부터 (예: 'new south wales' 가 'wales' 보다 먼저 → 영국으로 잘못 잡히지 않게)
_COUNTRY_RE = re.compile(r"(?<![a-z0-9])(" + "|".join(re.escape(w) for w in sorted(_BY_NAME, key=len, reverse=True)) + r")(?![a-z0-9])")


def countries_of(location: str, hints: list[str] | None = None) -> list[str]:
    """위치 글('Sydney, New South Wales, Australia; Tokyo, Japan', 'Costa Mesa, CA') → ['호주', '일본']
    hints: 수집처가 따로 준 나라 (ISO 코드 'US' 또는 영문 이름 'United States')"""
    out: list[str] = []
    for h in hints or []:
        h = h.strip()
        name = ISO.get(h.upper()) if len(h) == 2 else _BY_NAME.get(h.lower())
        if name and name not in out:
            out.append(name)
    low = (location or "").lower()
    for m in _COUNTRY_RE.finditer(low):       # 글에 나온 차례대로
        name = _BY_NAME[m.group(1)]
        if name not in out:
            out.append(name)
    if "미국" not in out and any(c in US_STATE_CODES for c in re.findall(r",\s*([A-Z]{2})\b", location or "")):
        out.append("미국")
    if _REMOTE.search(low):
        out.append("원격")
    return out


_REMOTE = re.compile(r"\b(remote|anywhere|home office|homeoffice)\b")


# ---------------------------------------------------------------- 국적·보안인가·비자
_NATION = {"germany": "독일", "france": "프랑스", "u.s.": "미국", "us": "미국", "united states": "미국", "american": "미국", "australian": "호주", "australia": "호주",
           "uk": "영국", "united kingdom": "영국", "british": "영국", "japanese": "일본", "taiwanese": "대만", "uae": "아랍에미리트",
           "eu": "EU", "german": "독일", "french": "프랑스", "canadian": "캐나다", "israeli": "이스라엘", "korean": "한국", "chinese": "중국",
           **{f"{p}ü{i}": "독일" for p in ("", "s") for i in (1, 2, 3)}}      # 독일 보안인가 SÜ1~3
_NATION_ALT = r"u\.s\.|us|united states|american|australian|australia|uk|united kingdom|british|japanese|taiwanese|uae|eu|german|french|canadian|israeli|korean|chinese"
_CITIZEN = re.compile(rf"(?<![a-z])({_NATION_ALT})\s+(citizens?|citizenship|nationals?|persons?)(?![a-z])"
                      rf"|(?<![a-z])(citizen|citizenship)\s+of\s+(the\s+)?({_NATION_ALT})(?![a-z])", re.I)
_PERSON_SET = re.compile(r"\b(must be|requires?|required|be)\b.{0,40}\b(citizen|citizenship)\b|\b(citizen|citizenship)\b.{0,30}\b(is |are )?required\b", re.I)
_CLEARANCE = re.compile(
    r"(?<!customs )(?<!medical )(?<!ground )\b(security|secret|top secret|ts/sci|sci|nv1|nv2|negative vetting|baseline|"
    r"sc|dv|developed vetting|government|active|current)\s+(security\s+)?clearances?\b"
    r"|\bclearance\s+(is\s+)?required\b|\b(obtain|maintain|hold)\s+(and\s+(maintain|hold)\s+)?(an?\s+|any\s+)?(active\s+|required\s+)?([a-z./ ]{0,30})clearances?\b"
    r"|\bsecurity check \(sc\)|\bsicherheits(ü|ue)berpr(ü|ue)fung|(?<![a-z0-9])s?(ü|ue)[1-3](?![a-z0-9])", re.I)
_US_ONLY = re.compile(r"(for candidates seeking to work in (the )?u\.?s\.? offices? only|for (u\.?s\.?|united states)[- ]based "
                      r"(roles|positions|candidates|employees)( only)?|applies (only )?to (u\.?s\.?|united states)[- ]based (roles|positions))"
                      r"[\s\S]{0,700}", re.I)      # 문단 몇 개에 걸쳐 있음
_ALLOWED = re.compile(r"(do not|don't|does not|must) hold citizenship (of|in) (.{0,250}?)(?=,? or if\b|\.\s|\n|$)", re.I)
_ALLOWED_NAMES = {"australia": "호주", "japan": "일본", "new zealand": "뉴질랜드", "switzerland": "스위스",
                  "european union": "EU", "nato": "NATO", "united kingdom": "영국", "canada": "캐나다", "israel": "이스라엘",
                  "korea": "한국", "south korea": "한국", "republic of korea": "한국", "taiwan": "대만", "singapore": "싱가포르"}
_ALLOWED_WORD = re.compile(r"(?<![a-z])(" + "|".join(sorted(map(re.escape, _ALLOWED_NAMES), key=len, reverse=True)) + r")(?![a-z])", re.I)
_CLEAR_NATION = re.compile(rf"(?<![a-z])(u\.s\.|us|uk|australian|australia|british|uae|german|germany|french|france|s?ü[1-3])(?![a-z0-9])", re.I)
# 요건이 아니라 '있으면 좋음'인 경우 (바로 뒤에 preferred·a plus 등)
_NICE = re.compile(r"[^.;\n]{0,40}?\b(preferred|desired|desirable|a plus|nice to have|an advantage|advantageous|bonus|helpful|beneficial|von vorteil|wünschenswert|ein plus)\b"
                   r"(?!\s*(:|qualifications|requirements|skills|experience|education|attributes))", re.I)   # 'PREFERRED QUALIFICATIONS' 제목은 아님
# 중국 공고: '中国国籍' 은 국적, '政审·涉密·保密资格' 은 보안 심사로 봄. '…者优先' 처럼 뒤에 优先·加分 이 오면 우대
_CN_CIT = re.compile(r"(中国|中华人民共和国)(国籍|公民)")
_CN_CLR = re.compile(r"政审|政治审查|政治背景审查|涉密|保密资格|保密资质|保密审查|军工保密")
_CN_NICE = re.compile(r"[^。；;\n]{0,30}?(优先|加分|更佳|为佳)")
_VISA_NO = re.compile(r"\b(not|unable to|cannot|can't|won't|will not|do not|does not|no)\s+(be able to\s+|currently\s+|offer(ing)?\s+|provide\s+)?"
                      r"(visa\s+|immigration\s+)?sponsor(ship)?\b|\bwithout\s+(the\s+need\s+for\s+)?(visa\s+)?sponsorship\b", re.I)
_VISA_YES = re.compile(r"\bvisa sponsorship (is |may be )?(available|provided|offered|possible)\b|\b(will|can|able to|happy to) sponsor\b"
                       r"|\b(relocation|visa) (and|&) (visa|relocation) (support|assistance|sponsorship)\b|\bsponsor (your |a )?(work )?visa\b", re.I)


def restriction(text: str, countries: list[str] | None = None) -> str:
    """본문에서 국적·보안인가 요건 찾기 → '미국 국적·보안인가 필요' / '미국 국적·호주 보안인가 필요' / '보안인가 필요' / ''
    (미국 'U.S. Person' 은 시민권자와 영주권자를 뜻하지만 '국적'으로 묶어 표시)"""
    if not text:
        return ""
    if countries and "미국" not in countries:     # 미국 밖 근무지 공고의 '미국 사무소 지원자만 해당' 문단은 빼고 본다
        text = _US_ONLY.sub(" ", text)
    cit: list[str] = []      # 국적 요건 나라
    clr: list[str] = []      # 보안인가 나라
    need_cit = need_clr = False
    # 'citizenship of Australia, Japan, … or NATO' 처럼 허용 국적을 나열한 문장 (미국 ITAR 허용국)
    allowed: list[str] = []
    for m in _ALLOWED.finditer(text):
        names = [_ALLOWED_NAMES[w.lower()] for w in _ALLOWED_WORD.findall(m.group(3))]
        if "한국" in names:      # 한국이 허용국에 있으면 이 문장은 제한이 아님
            continue
        allowed += [n for n in names if n not in allowed]
    text = _ALLOWED.sub(" ", text)
    for m in _CITIZEN.finditer(text):
        if _NICE.match(text, m.end()):
            continue
        need_cit = True
        n = _NATION.get((m.group(1) or m.group(5) or "").lower())
        if n and n not in cit:
            cit.append(n)
    if not need_cit and _PERSON_SET.search(text):
        need_cit = True
    for m in _CN_CIT.finditer(text):
        if not _CN_NICE.match(text, m.end()):
            need_cit = True
            if "중국" not in cit:
                cit.append("중국")
    for m in _CN_CLR.finditer(text):
        if not _CN_NICE.match(text, m.end()):
            need_clr = True
            if "중국" not in clr:
                clr.append("중국")
    for m in _CLEARANCE.finditer(text):
        if _NICE.match(text, m.end()):
            continue
        need_clr = True
        for w in _CLEAR_NATION.findall(text[max(0, m.start() - 40):m.end()]):
            n = _NATION.get(w.lower())
            if n and n not in clr:
                clr.append(n)
    if allowed and not cit:
        cit = [f"지정({'·'.join(allowed)})"]
        need_cit = True
    if not (need_cit or need_clr):
        return ""
    if need_cit and need_clr and (not clr or clr == cit):
        return (f"{'·'.join(cit)} " if cit else "") + "국적·보안인가 필요"
    parts = []
    if need_cit:
        parts.append((f"{'·'.join(cit)} " if cit else "") + "국적")
    if need_clr:
        parts.append((f"{'·'.join(clr)} " if clr else "") + "보안인가")
    return "·".join(parts) + " 필요"


def visa(text: str) -> str:
    if not text:
        return ""
    if _VISA_NO.search(text):
        return "안 함"
    if _VISA_YES.search(text):
        return "지원"
    return ""


# ---------------------------------------------------------------- 경력
_INTERN = re.compile(r"\b(intern|internship|co-?op|werkstudent|working student|praktikum|praktikant|stage|stagiaire|apprentice|trainee)\b", re.I)
_RANGE = re.compile(r"\b(associate|junior|entry)\b\s*[-–/]\s*(senior|staff|principal|lead)\b", re.I)
_SENIOR = re.compile(r"\b(senior|sr\.?|staff|principal|lead|manager|director|head|chief|vp|vice president|fellow|"
                     r"architect|supervisor)\b", re.I)
_JUNIOR = re.compile(r"\b(new grad|graduate|entry[- ]level|junior|jr\.?|associate|early career)\b", re.I)
_ROMAN = re.compile(r"\b(I|II|III|IV|V)\s*(?=$|[-–,(/])")     # 'Engineer II', 'Technician I - Night' (대문자만)


_CN_INTERN = re.compile(r"实习")
_CN_JUNIOR = re.compile(r"应届|校招|届[)）]|毕业生|初级|助理")
_CN_SENIOR = re.compile(r"资深|高级|专家|总监|主管|负责人|经理|首席|架构师")


def career(title: str) -> str:
    t = title or ""
    if _INTERN.search(t) or _CN_INTERN.search(t):
        return "인턴"
    if _CN_JUNIOR.search(t):
        return "신입"
    if _CN_SENIOR.search(t):
        return "경력"
    if _RANGE.search(t):
        return "신입·경력"
    roman = _ROMAN.search(t)
    if _SENIOR.search(t) or (roman and roman.group(1) != "I"):
        return "경력"
    if _JUNIOR.search(t) or roman:
        return "신입"
    return ""


# ---------------------------------------------------------------- 수집·정리
def collect(cfg: cfgmod.Config, today: date, tally: base.Tally) -> list[tuple[Job, str]]:
    raw: list[tuple[Job, str]] = []
    s = ats.session()
    log.info("해외 채용 사이트 %d곳", len(cfg.sites))
    for company, spec in cfg.sites:
        try:
            got = ats.fetch_site(s, spec, company, today)
        except Exception as e:      # 한 회사 실패가 다른 회사를 막지 않도록
            tally.bad(company, ats.label(spec), e)
            log.warning("%s (%s) 실패: %s", company, spec, str(e)[:200])
            continue
        for j, _ in got:
            j.source = company      # 수집 현황·지난 목록 이어 받기를 회사 단위로
        tally.ok(company, len(got))
        raw += got
        log.info("%-20s %s %d건", company, ats.label(spec), len(got))
    return raw


def tidy(raw: list[tuple[Job, str]], cfg: cfgmod.Config, today: date) -> list[Job]:
    t = today.isoformat()
    # 검색어로 찾아 온 수집처(Workday)는 엉뚱한 공고가 섞여 있어 '이름*' 규칙을 늘 적용
    searched = {name for name, spec in cfg.sites if spec.strip().lower().startswith("workday:")}
    by_key: dict[str, Job] = {}
    for j, text in raw:
        j.title = " ".join(j.title.split())
        if not j.title or (j.end and j.end < t) or j.key in by_key:
            continue
        j.countries = countries_of(j.location, j.countries)
        # '이름*' 큰 회사도 미국 밖 지사 공고는 모두 받음 (지사 규모가 작고, 한국 지원자에게 기회가 되는 곳이라)
        abroad = bool(j.countries) and "미국" not in j.countries and j.countries != ["원격"] and j.company not in searched
        if not cfg.classify(j, extra=j.sector, all_jobs=abroad):
            continue
        j.restrict = restriction(text, j.countries)
        j.visa = visa(text)
        j.career = career(j.title) or j.career      # 제목으로 모르면 수집처가 준 구분 (중국 校招 → 신입)
        by_key[j.key] = j

    # 같은 회사·같은 제목이 근무지만 달리 여러 건이면 하나로 (근무지·나라를 합치고 나머지는 '다른 근무지' 링크로)
    merged: dict[tuple[str, str], Job] = {}
    for j in by_key.values():
        k = (norm_company(j.company), norm_title(j.title))
        cur = merged.get(k)
        if cur is None:
            merged[k] = j
            continue
        cur.alt.append({"source": j.location or j.company, "url": j.url, "key": j.key})
        if j.location and j.location not in cur.location:
            cur.location = f"{cur.location}; {j.location}" if cur.location else j.location
        cur.countries = list(dict.fromkeys(cur.countries + j.countries))
        cur.posted = max(cur.posted, j.posted)
        if not j.restrict:          # 근무지 중 한 곳이라도 요건이 없으면 '요건 없음'으로 (숨기지 않도록)
            cur.restrict = ""
        cur.visa = cur.visa or j.visa
        cur.groups = list(dict.fromkeys(cur.groups + j.groups))
        cur.roles = [r for r in dict.fromkeys(cur.roles + j.roles) if r != "기타"] or ["기타"]
    jobs = list(merged.values())
    jobs.sort(key=lambda j: (j.posted or "0000"), reverse=True)
    return jobs


def main() -> int:
    base.setup_logging()
    today = date.today()
    if "--retry" in sys.argv and not needs_retry(today):
        log.info("해외: 오늘 수집에서 실패한 곳이 없어 다시 돌리지 않음")
        return 0
    cfg = cfgmod.load(SETTINGS)
    log.info("해외 수집 시작 %s", today)
    tally = base.Tally()
    raw = collect(cfg, today, tally)
    jobs = base.carry_over(tidy(raw, cfg, today), tally, today, app_data=APP_DATA)
    first = base.mark_new(jobs, today, seen_path=SEEN)
    kept: dict[str, int] = {}
    for j in jobs:
        kept[j.source] = kept.get(j.source, 0) + 1
    status = tally.status(kept)
    new = sum(1 for j in jobs if first.get(j.key) == today.isoformat())
    log.info("해외 정리 완료: 공고 %d건 (신규 %d건, 국적·보안인가 요건 %d건)",
             len(jobs), new, sum(bool(j.restrict) for j in jobs))
    now = datetime.now()
    log.info("저장: %s", export_json.write(jobs, first, status, now, APP_DATA, cfg, compact=True))
    try:
        log.info("저장: %s", export_xlsx.write(jobs, first, status, now, XLSX, today))
    except PermissionError:
        log.warning("엑셀 파일이 열려 있어 저장하지 못함")
    return 0 if jobs else 1


def needs_retry(today: date) -> bool:
    """오후 재시도: 오늘 해외 수집이 없었거나 실패·지난 목록으로 버틴 회사가 있으면 True"""
    try:
        d = json.loads(APP_DATA.read_text(encoding="utf-8"))
    except Exception:
        return True
    if not str(d.get("updated", "")).startswith(today.isoformat()):
        return True
    return any("실패" in str(v) or "지난 목록" in str(v) for v in (d.get("status") or {}).values())


if __name__ == "__main__":
    sys.exit(main())
