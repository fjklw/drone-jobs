"""공고별 '준비 포인트' — 공고 본문을 Claude API 로 읽어 경력 이직 지원자용으로 요약 → docs/advice.json

- 대상: 사람인·한화·잡알리오 공고. 잡코리아·잡플렉스는 robots 가 본문 수집(AI 포함)을 막아 제외 → 앱에는 요령집만.
- 공고 원문은 저장하지 않는다. 요약 결과만 공개 저장소에 올라간다.
- 한 번 분석한 공고는 다시 분석하지 않는다. 실행당 ADVICE_MAX 건까지 (비용 한도).
- ANTHROPIC_API_KEY 가 없으면 아무것도 하지 않는다.

환경변수: ANTHROPIC_API_KEY, ADVICE_MODEL (기본 claude-opus-5-5), ADVICE_EFFORT (기본 low), ADVICE_MAX (기본 40)
"""
from __future__ import annotations

import json
import logging
import os
import re
from concurrent.futures import ThreadPoolExecutor
from datetime import date, timedelta
from pathlib import Path

from .models import Job
from .sources import alio, hanwha, saramin

log = logging.getLogger("jobs")

# 수집처 이름 → 본문 가져오기 (공고 id → 글자)
DETAIL = {saramin.NAME: saramin.detail, hanwha.NAME: hanwha.detail, alio.NAME: alio.detail}
DEFAULT_MODEL = "claude-opus-5-5"
FALLBACK_MODELS = {"claude-opus-5-5", "claude-sonnet-5-5"}   # 서버 측 거절 대체(fallbacks) 를 쓸 수 있는 모델
PRICE = {  # $ / 1M tokens (입력, 출력) — 로그의 비용 추정용 (2026-11 기준)
    "claude-opus-5-5": (4.0, 20.0), "claude-sonnet-5-5": (2.0, 10.0), "claude-haiku-5-5": (0.10, 0.50),
}
MAX_CHARS = 6000          # 모델에 보내는 본문 최대 글자 수
MIN_CHARS = 150           # 이보다 짧으면 본문이 이미지인 공고로 봄
KEEP_DAYS = 30            # 목록에서 빠진 공고의 분석을 지우기까지
WORKERS = 4
FIELDS = ("must", "plus", "pitch", "portfolio", "interview", "caution")

SYSTEM = """당신은 한국 방산·드론·항공우주 업계 채용 컨설턴트입니다.
채용 공고 하나를 읽고, 이 분야에서 일하다가 **경력으로 이직하려는 엔지니어**가 이 공고에 붙기 위해 무엇을 준비해야 하는지 정리합니다.

규칙
- 공고에 적힌 내용만 근거로 씁니다. 공고에 없는 회사 정보·연봉·전형을 지어내지 않습니다. 일반론은 '공고에 직접 나오지 않지만' 처럼 구분합니다.
- 짧고 구체적인 한국어 문장으로, 항목마다 한 줄씩 씁니다. 각 목록은 2~5개.
- 방산 공고라면 경력기술서·포트폴리오에 전 직장의 기밀·내부 도면·성능 수치를 넣지 말고 일반화해서 쓰라는 점을 반영합니다.
- 헤드헌터 공고(회사명을 가린 공고), 계약직·파견, 경력 연차 조건처럼 지원 전에 확인할 점이 있으면 caution 에 씁니다.

출력 필드
- summary: 이 공고가 찾는 사람 한 줄 요약
- must: 필수 자격·스펙 (공고 기준)
- plus: 우대 사항 (공고 기준)
- pitch: 경력자가 서류·면접에서 강조할 경험과 성과
- portfolio: 이 공고에 맞춘 경력기술서·포트폴리오 작성 팁
- interview: 나올 만한 면접 질문 3개
- caution: 지원 전 확인할 점 (없으면 빈 목록)"""

SCHEMA = {
    "type": "object",
    "properties": {"summary": {"type": "string"},
                   **{f: {"type": "array", "items": {"type": "string"}} for f in FIELDS}},
    "required": ["summary", *FIELDS],
    "additionalProperties": False,
}

_FOCUS = re.compile(r"자격|우대|주요\s*업무|담당\s*업무|업무\s*내용|모집\s*분야|모집\s*단위|전형|필수|경력")


def focus(text: str, limit: int = MAX_CHARS) -> str:
    """긴 본문은 자격·우대·업무·전형 주변만 남긴다."""
    text = re.sub(r"\n{2,}", "\n", text).strip()
    if len(text) <= limit:
        return text
    spans: list[list[int]] = []
    for m in _FOCUS.finditer(text):
        a, b = max(0, m.start() - 150), min(len(text), m.start() + 1200)
        if spans and a <= spans[-1][1]:
            spans[-1][1] = max(spans[-1][1], b)
        else:
            spans.append([a, b])
    out = "\n…\n".join(text[a:b] for a, b in spans) if spans else text
    return out[:limit]


def source_of(j: Job) -> tuple[str, str] | None:
    """분석에 쓸 (수집처, 공고 id). 대표 수집처가 안 되면 같은 공고의 다른 수집처에서 찾는다."""
    if j.source in DETAIL:
        return j.source, j.id
    for a in j.alt:
        src, _, jid = (a.get("key") or "").partition(":")
        if src in DETAIL and jid:
            return src, jid
    return None


def pick(jobs: list[Job], done: dict, first: dict[str, str], today: str, limit: int) -> list[Job]:
    """아직 분석하지 않은 공고를 신규 → 기업 목록 → 마감 임박 순으로 limit 건"""
    todo = [j for j in jobs if j.key not in done and source_of(j)]

    def rank(j: Job):
        return (first.get(j.key) != today, j.matched_by != "기업", j.end or "9999")
    return sorted(todo, key=rank)[:limit]


def _user_msg(j: Job, body: str) -> str:
    meta = " / ".join(x for x in (j.career, j.edu, j.location, j.emp_type, j.end_text) if x)
    return (f"회사: {j.company}\n제목: {j.title}\n조건: {meta}\n분야: {', '.join(j.groups)} · 직무: {', '.join(j.roles)}\n"
            f"\n<공고 본문>\n{body}\n</공고 본문>")


def _clean(data: dict) -> dict:
    out = {"summary": str(data.get("summary", "")).strip()[:200]}
    for f in FIELDS:
        v = data.get(f) or []
        out[f] = [str(x).strip()[:300] for x in v if str(x).strip()][:6]
    return out


class Advisor:
    def __init__(self, client, model: str, effort: str):
        self.client, self.model, self.effort = client, model, effort
        self.tokens = [0, 0]

    def ask(self, j: Job, body: str) -> dict:
        kw = dict(
            model=self.model, max_tokens=16000, system=SYSTEM,
            messages=[{"role": "user", "content": _user_msg(j, body)}],
            output_config={"effort": self.effort, "format": {"type": "json_schema", "schema": SCHEMA}},
        )
        if self.model in FALLBACK_MODELS:   # 안전 분류기가 잘못 거절하면 서버가 다른 모델로 다시 시도
            r = self.client.beta.messages.create(betas=["server-side-fallback-2026-07-01"], fallbacks="default", **kw)
        else:
            r = self.client.messages.create(**kw)
        self.tokens[0] += r.usage.input_tokens
        self.tokens[1] += r.usage.output_tokens
        if r.stop_reason == "refusal":
            return {"note": "AI가 이 공고의 분석을 거절했습니다."}
        if r.stop_reason == "max_tokens":
            return {"note": "분석이 너무 길어져 중간에 끊겼습니다."}
        text = next((b.text for b in r.content if b.type == "text"), "")
        return _clean(json.loads(text))

    def cost(self) -> float:
        pi, po = PRICE.get(self.model, (0.0, 0.0))
        return self.tokens[0] / 1e6 * pi + self.tokens[1] / 1e6 * po


def load(path: Path) -> dict:
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except (FileNotFoundError, ValueError):
        return {}


def prune(done: dict, keys: set[str], today: date) -> dict:
    """지금 목록에 있는 공고는 seen 을 오늘로, 빠진 지 KEEP_DAYS 넘은 것은 지움"""
    t, old = today.isoformat(), (today - timedelta(days=KEEP_DAYS)).isoformat()
    out = {}
    for k, v in done.items():
        if k in keys:
            v["seen"] = t
        if v.get("seen", v.get("date", t)) >= old:
            out[k] = v
    return out


def run(jobs: list[Job], first: dict[str, str], today: date, path: Path, client=None) -> str:
    """분석하고 저장. 반환: 수집 현황에 보일 한 줄"""
    done = prune(load(path), {j.key for j in jobs}, today)
    t = today.isoformat()
    if client is None:
        if not os.environ.get("ANTHROPIC_API_KEY"):
            path.write_text(json.dumps(done, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
            return f"꺼짐 (ANTHROPIC_API_KEY 없음) · 분석된 공고 {len(done)}건"
        import anthropic
        client = anthropic.Anthropic()
    model = os.environ.get("ADVICE_MODEL") or DEFAULT_MODEL
    limit = int(os.environ.get("ADVICE_MAX") or 40)
    adv = Advisor(client, model, os.environ.get("ADVICE_EFFORT") or "low")

    todo = pick(jobs, done, first, t, limit)
    bodies: dict[str, str] = {}
    for j in todo:                                   # 본문은 사이트에 부담 주지 않게 차례로
        src, jid = source_of(j)
        try:
            bodies[j.key] = focus(DETAIL[src](jid))
        except Exception as e:
            log.warning("본문 가져오기 실패 %s: %s", j.key, str(e)[:120])

    def one(j: Job) -> tuple[str, dict]:
        body = bodies[j.key]
        if len(body) < MIN_CHARS:
            return j.key, {"note": "공고 본문이 이미지로 되어 있어 분석하지 못했습니다. 원문을 확인하세요."}
        return j.key, adv.ask(j, body)

    ok = fail = 0
    with ThreadPoolExecutor(WORKERS) as ex:
        futs = [ex.submit(one, j) for j in todo if j.key in bodies]
        for f in futs:
            try:
                k, res = f.result()
            except Exception as e:                    # API 오류 하나가 나머지를 막지 않도록
                fail += 1
                log.warning("AI 분석 실패: %s", str(e)[:200])
                continue
            done[k] = {**res, "model": model, "date": t, "seen": t}
            ok += 1
    path.write_text(json.dumps(done, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    left = sum(1 for j in jobs if j.key not in done and source_of(j))
    msg = f"새로 {ok}건 · 분석된 공고 {len(done)}건 · 남은 {left}건"
    if fail:
        msg += f" · 실패 {fail}"
    log.info("AI 분석: %s (%s, 토큰 입력 %d / 출력 %d, 약 $%.2f)", msg, model, *adv.tokens, adv.cost())
    return msg
