"""지원 요령집: 지원요령/*.md → docs/guide.json (앱의 공고 상세·요령 화면)

파일 이름 규칙
  공통_<제목>.md   모든 공고에 붙는 요령 (예: 공통_경력이직.md)
  분야_<분야>.md   검색설정.txt 의 분야 이름 그대로 (예: 분야_방산.md, 분야_공공·연구기관.md)
  직무_<직무>.md   검색설정.txt [직무] 이름 그대로 (예: 직무_SW·임베디드.md)
  회사_<이름>.md   첫 줄 '별칭: 이름1, 이름2' 로 공고의 회사명과 맞춘다. 둘째 줄 '확인: 날짜'
본문은 '## 소제목', '- 목록', 일반 문장만 쓴다 (앱의 작은 렌더러가 이것만 그림).
"""
from __future__ import annotations

import json
from dataclasses import dataclass, field
from pathlib import Path

from .config import Company
from .models import Job


@dataclass
class CompanyGuide:
    name: str
    names: list[str]
    checked: str
    text: str
    company: Company = field(init=False)

    def __post_init__(self) -> None:
        self.company = Company(group="", names=self.names or [self.name])


@dataclass
class Guide:
    common: list[tuple[str, str]] = field(default_factory=list)   # (제목, 본문)
    groups: dict[str, str] = field(default_factory=dict)
    roles: dict[str, str] = field(default_factory=dict)
    companies: list[CompanyGuide] = field(default_factory=list)

    def company_of(self, company: str) -> str:
        """공고 회사명에 맞는 회사 요령 이름 ("" = 없음)"""
        for c in self.companies:
            if c.company.matches(company):
                return c.name
        return ""


def _read(p: Path) -> tuple[dict[str, str], str]:
    head: dict[str, str] = {}
    lines = p.read_text(encoding="utf-8-sig").splitlines()
    while lines and (":" in lines[0] and lines[0].split(":", 1)[0].strip() in ("별칭", "확인")):
        k, v = lines.pop(0).split(":", 1)
        head[k.strip()] = v.strip()
    return head, "\n".join(lines).strip()


def load(folder: Path) -> Guide:
    g = Guide()
    if not folder.is_dir():
        return g
    for p in sorted(folder.glob("*.md")):
        kind, _, name = p.stem.partition("_")
        if not name:
            continue
        head, text = _read(p)
        if kind == "공통":
            g.common.append((name, text))
        elif kind == "분야":
            g.groups[name] = text
        elif kind == "직무":
            g.roles[name] = text
        elif kind == "회사":
            names = [x.strip() for x in head.get("별칭", "").split(",") if x.strip()]
            if name not in names:
                names.insert(0, name)
            g.companies.append(CompanyGuide(name, names, head.get("확인", ""), text))
    return g


def write(g: Guide, path: Path) -> Path:
    data = {
        "schema": 1,
        "common": [{"title": t, "text": x} for t, x in g.common],
        "groups": g.groups,
        "roles": g.roles,
        "companies": [{"name": c.name, "names": c.names, "checked": c.checked, "text": c.text} for c in g.companies],
    }
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    return path


def tag(jobs: list[Job], g: Guide) -> dict[str, str]:
    """공고 key → 회사 요령 이름 (jobs.json 의 guide 필드)"""
    out = {}
    for j in jobs:
        n = g.company_of(j.company)
        if n:
            out[j.key] = n
    return out
