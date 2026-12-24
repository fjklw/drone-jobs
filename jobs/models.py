from __future__ import annotations

import re
from dataclasses import dataclass, field


@dataclass
class Job:
    source: str            # 수집기 이름 (사람인, 잡코리아, 잡알리오, 한화 …)
    id: str                # 수집처 안의 공고 번호
    title: str
    company: str
    url: str               # 휴대폰 브라우저로 열 공고 주소
    end: str = ""          # 마감일 yyyy-mm-dd. "" = 상시·채용시·미표시
    end_text: str = ""     # 마감 표시 원문 (상시채용, 채용시 마감 …)
    posted: str = ""       # 등록일 yyyy-mm-dd (알 수 있으면)
    career: str = ""       # 신입 / 경력 3년↑ / 신입·경력 …
    edu: str = ""
    location: str = ""
    emp_type: str = ""     # 정규직 / 계약직 …
    sector: str = ""       # 수집처가 붙인 직무·업종 문구 (분류에만 씀)
    matched_by: str = ""   # "기업" (기업 목록) / "검색어" / "기관"
    groups: list[str] = field(default_factory=list)             # 분야: 방산·드론·항공우주·공공·연구기관
    roles: list[str] = field(default_factory=list)              # 직무: 연구개발·SW …
    alt: list[dict] = field(default_factory=list)               # 같은 공고의 다른 수집처 [{source,url}]
    last_seen: str = ""    # 수집처에서 마지막으로 확인한 날. "" = 오늘 (지난 목록에서 이어 받은 공고만 값이 있음)
    # 해외 공고만 (jobs/overseas.py)
    countries: list[str] = field(default_factory=list)          # 근무 국가 (한글, 여러 곳 가능)
    api: str = ""          # 해외: 앱이 공고 본문을 받아 번역할 곳 '종류:회사:공고번호' (예: greenhouse:anduril:123)
    restrict: str = ""     # 국적·보안인가 요건 (예: "미국 국적·보안인가 필요"). "" = 본문에 없음
    visa: str = ""         # 비자 후원: "지원" / "안 함" / "" (언급 없음)

    @property
    def key(self) -> str:
        return f"{self.source}:{self.id}"


_CORP = re.compile(r"\(주\)|㈜|\(유\)|\(재\)|\(사\)|주식회사|유한회사|재단법인|사단법인|\(株\)|co\.,?\s*ltd\.?|inc\.?|corp\.?", re.I)


def norm_company(s: str) -> str:
    """회사명 비교용: 법인 표기·공백·괄호 제거, 소문자"""
    s = _CORP.sub("", s or "")
    return re.sub(r"[\s()\[\]·.,\-_/]", "", s).lower()


def norm_title(s: str) -> str:
    """제목 비교용(중복 판정): 괄호 속 회사명·기호·공백 제거 (한자는 남김 — 중국 공고 제목이 모두 같아지지 않게)"""
    s = re.sub(r"\[[^\]]*\]|\([^)]*\)|【[^】]*】", "", s or "")
    return re.sub(r"[^0-9a-zA-Z가-힣\u4e00-\u9fff]", "", s).lower()
