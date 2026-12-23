"""검색설정.txt 읽기 + 공고 분류(분야·직무) 판정."""
from __future__ import annotations

import re
from dataclasses import dataclass, field
from pathlib import Path

from .models import Job, norm_company


@dataclass
class Company:
    group: str
    names: list[str]            # 첫 번째가 정식 이름, 나머지는 별칭
    need_word: bool = False     # '이름*' → 회사 공고 중 검색어가 들어간 것만 (예: 대한항공 → 항공우주 관련만)

    @property
    def name(self) -> str:
        return self.names[0]

    def matches(self, company: str) -> bool:
        """이름이 같거나, 뒤에 사업장 이름만 붙은 경우 (예: 풍산 ≠ 풍산공원묘원, 현대로템 = 현대로템창원공장)"""
        c = norm_company(company)
        for n in map(norm_company, self.names):
            if n and c.startswith(n):
                rest = c[len(n):]
                if not rest or _BRANCH.fullmatch(rest):
                    return True
        return False


_BRANCH = re.compile(r".{0,8}(본사|본점|지사|지점|공장|사업장|사업부|사업본부|연구소|연구센터|캠퍼스)")


@dataclass
class Group:
    name: str
    words: list[str] = field(default_factory=list)
    companies: list[Company] = field(default_factory=list)
    orgs: list[str] = field(default_factory=list)


@dataclass
class Config:
    groups: list[Group]
    ignore: list[str]
    exclude: list[str]
    roles: list[tuple[str, list[str]]]
    sites: list[tuple[str, str]] = field(default_factory=list)   # 해외설정: (회사 이름, "greenhouse:주소" …)

    # ---------- 편의 ----------
    @property
    def companies(self) -> list[Company]:
        return [c for g in self.groups for c in g.companies]

    @property
    def search_words(self) -> list[str]:
        """사람인·잡코리아 검색어 (공공기관 분야 전용 검색어 포함, 중복 제거)"""
        out: list[str] = []
        for g in self.groups:
            if g.orgs:   # 공공기관 분야의 검색어는 잡알리오에서만 씀
                continue
            for w in g.words:
                if w not in out:
                    out.append(w)
        return out

    @property
    def orgs(self) -> list[str]:
        return [o for g in self.groups for o in g.orgs]

    @property
    def org_words(self) -> list[str]:
        return [w for g in self.groups if g.orgs for w in g.words]

    @property
    def group_names(self) -> list[str]:
        return [g.name for g in self.groups]

    @property
    def role_names(self) -> list[str]:
        return [r for r, _ in self.roles] + ["기타"]

    # ---------- 판정 ----------
    def _clean(self, text: str) -> str:
        t = text or ""
        for w in self.ignore:
            t = t.replace(w, " ")
        return t.lower()

    def word_hits(self, text: str, words: list[str]) -> list[str]:
        t = self._clean(text)
        return [w for w in words if _has(t, w.lower())]

    def excluded(self, job: Job) -> bool:
        t = f"{job.title} {job.company}".lower()
        return any(w and w.lower() in t for w in self.exclude)

    def company_of(self, company: str) -> Company | None:
        for c in self.companies:
            if c.matches(company):
                return c
        return None

    def classify(self, job: Job, public: bool = False, extra: str = "", all_jobs: bool = False) -> bool:
        """분야·직무 태그를 붙이고, 수집 대상이면 True.
        public=True 는 잡알리오 공고 (기관 목록 또는 공공기관 검색어로만 판정).
        extra: 분야 판정에 같이 볼 글 (해외 회사 사이트의 부서 이름 등)
        all_jobs: '이름*' 회사라도 이 공고는 검색어 없이 받음 (해외 큰 회사의 미국 밖 지사 공고)"""
        if self.excluded(job):
            return False
        # 분야는 제목·회사명으로만 판정 (수집처의 업종 분류 문구는 너무 넓어 엉뚱한 공고가 걸림)
        text = f"{job.title} {job.company} {extra}"
        groups: list[str] = []
        how = ""
        if public:
            g = next((g for g in self.groups if job.company in g.orgs), None)
            if g:
                groups.append(g.name)
                how = "기관"
            elif self.word_hits(job.title, self.org_words):
                groups += [g.name for g in self.groups if g.orgs]
                how = "검색어"
            # 공공기관 공고도 제목에 드론·방산 말이 있으면 그 분야를 같이 붙임
            groups += [g.name for g in self.groups if not g.orgs and self.word_hits(job.title, g.words)]
        else:
            comp = self.company_of(job.company)
            hits = [g.name for g in self.groups if not g.orgs and self.word_hits(text, g.words)]
            if comp and (not comp.need_word or hits or all_jobs):
                groups.append(comp.group)
                how = "기업"
            if hits:
                groups += hits
                how = how or "검색어"
        if not how:
            return False
        job.groups = list(dict.fromkeys(groups))
        job.matched_by = how
        role_text = self._clean(f"{job.title} {job.sector}")
        job.roles = [r for r, ws in self.roles if any(_has(role_text, w.lower()) for w in ws)] or ["기타"]
        return True


def _has(text: str, word: str) -> bool:
    """영문 낱말·약어(UAV, AI, drone …)는 낱말 경계로(복수형 -s·-es 포함), 한글은 포함 여부로 찾는다."""
    if re.fullmatch(r"[a-z0-9/&\-]+", word):
        return re.search(rf"(?<![a-z0-9]){re.escape(word)}(?:e?s)?(?![a-z0-9])", text) is not None
    return word in text


def _split(s: str) -> list[str]:
    return [x.strip() for x in s.split(",") if x.strip()]


def load(path: Path) -> Config:
    groups: list[Group] = []
    ignore: list[str] = []
    exclude: list[str] = []
    roles: list[tuple[str, list[str]]] = []
    sites: list[tuple[str, str]] = []
    section = ""
    for raw in path.read_text(encoding="utf-8").splitlines():
        line = raw.split("#", 1)[0].strip()
        if not line:
            continue
        m = re.fullmatch(r"\[(.+)\]", line)
        if m:
            section = m.group(1).strip()
            if section.startswith("분야:"):
                groups.append(Group(section.split(":", 1)[1].strip()))
            continue
        if section.startswith("분야:"):
            g = groups[-1]
            key, _, val = line.partition(":")
            key = key.strip()
            if key == "검색어":
                g.words += _split(val)
            elif key == "기관":
                g.orgs += _split(val)
            elif key == "기업":
                for item in _split(val):
                    need = item.endswith("*")
                    names = [n.strip() for n in item.rstrip("*").split("/") if n.strip()]
                    g.companies.append(Company(g.name, names, need))
        elif section == "무시":
            ignore += _split(line)
        elif section == "제외":
            exclude += _split(line)
        elif section == "직무":
            name, _, val = line.partition("=")
            roles.append((name.strip(), _split(val)))
        elif section == "채용 사이트":
            name, _, val = line.partition("=")
            if name.strip() and val.strip():
                sites.append((name.strip(), val.strip()))
    return Config(groups, ignore, exclude, roles, sites)
