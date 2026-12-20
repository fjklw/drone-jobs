"""AI 준비 포인트: 대상 선정·한도·저장·정리 (가짜 클라이언트, 네트워크 없음)"""
import json
import os
import tempfile
import unittest
from datetime import date
from pathlib import Path
from types import SimpleNamespace
from unittest import mock

from jobs import advise
from jobs.models import Job

TODAY = date(2026, 12, 20)
ANSWER = {"summary": "위성 시험장비 경력자", "must": ["경력 10년"], "plus": ["국방 분야"], "pitch": ["EGSE 설계"],
          "portfolio": ["시험 장비 구성도는 일반화"], "interview": ["Q1", "Q2", "Q3"], "caution": []}


class FakeClient:
    def __init__(self, stop="end_turn"):
        self.calls, self.stop = [], stop
        self.messages = SimpleNamespace(create=self._create)
        self.beta = SimpleNamespace(messages=SimpleNamespace(create=self._create))

    def _create(self, **kw):
        self.calls.append(kw)
        return SimpleNamespace(stop_reason=self.stop, usage=SimpleNamespace(input_tokens=1000, output_tokens=300),
                               content=[SimpleNamespace(type="text", text=json.dumps(ANSWER, ensure_ascii=False))])


def J(src, jid, **kw):
    return Job(source=src, id=jid, title=kw.pop("title", f"{src}{jid}"), company="(주)가", url="u", **kw)


BODY = "주요업무\n- 시험장비 개발\n자격요건\n- 경력 5년 이상\n" * 10


class Pick(unittest.TestCase):
    def test_sources_and_alt(self):
        jk = J("잡코리아", "1")
        jk_with_saramin = J("잡코리아", "2", alt=[{"source": "사람인", "url": "u", "key": "사람인:77"}])
        self.assertIsNone(advise.source_of(jk))
        self.assertEqual(advise.source_of(jk_with_saramin), ("사람인", "77"))
        self.assertIsNone(advise.source_of(J("회사 채용 사이트", "koreaaero-1")))

    def test_order_and_limit(self):
        jobs = [J("사람인", "1", end="2027-01-30"), J("사람인", "2", end="2026-12-22"),
                J("사람인", "3", matched_by="기업"), J("사람인", "4"), J("잡코리아", "5")]
        first = {"사람인:4": "2026-12-20"}
        got = advise.pick(jobs, {"사람인:1": {}}, first, "2026-12-20", 3)
        self.assertEqual([j.key for j in got], ["사람인:4", "사람인:3", "사람인:2"])

    def test_focus(self):
        long = "메뉴 " * 4000 + "\n자격요건\n- 필수 경력" + " 기타" * 3000
        out = advise.focus(long, 2000)
        self.assertLessEqual(len(out), 2000)
        self.assertIn("자격요건", out)


class Run(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.path = Path(self.tmp.name) / "advice.json"

    def tearDown(self):
        self.tmp.cleanup()

    def run_with(self, jobs, client, env=None, bodies=None):
        env = {"ADVICE_MAX": "2", **(env or {})}
        fake = {k: (lambda jid, k=k: (bodies or {}).get(jid, BODY)) for k in advise.DETAIL}
        with mock.patch.dict(os.environ, env), mock.patch.dict(advise.DETAIL, fake):
            return advise.run(jobs, {}, TODAY, self.path, client=client)

    def test_limit_store_and_skip_done(self):
        jobs = [J("사람인", str(i)) for i in range(3)] + [J("잡코리아", "9")]
        c = FakeClient()
        msg = self.run_with(jobs, c)
        data = json.loads(self.path.read_text(encoding="utf-8"))
        self.assertEqual(len(data), 2)
        self.assertIn("남은 1건", msg)
        self.assertEqual(data["사람인:0"]["must"], ["경력 10년"])
        self.assertEqual(data["사람인:0"]["model"], advise.DEFAULT_MODEL)
        self.assertIn("fallbacks", c.calls[0])                       # Opus 5.5 → 서버 fallback 켬
        self.assertEqual(c.calls[0]["output_config"]["format"]["type"], "json_schema")
        c2 = FakeClient()
        self.run_with(jobs, c2)
        self.assertEqual(len(c2.calls), 1)                            # 이미 한 2건은 다시 안 함

    def test_haiku_has_no_fallbacks(self):
        c = FakeClient()
        self.run_with([J("사람인", "1")], c, {"ADVICE_MODEL": "claude-haiku-5-5"})
        self.assertNotIn("fallbacks", c.calls[0])

    def test_image_only_and_refusal(self):
        c = FakeClient(stop="refusal")
        self.run_with([J("사람인", "1"), J("사람인", "2")], c, bodies={"1": "이미지"})
        data = json.loads(self.path.read_text(encoding="utf-8"))
        self.assertIn("이미지", data["사람인:1"]["note"])
        self.assertIn("거절", data["사람인:2"]["note"])
        self.assertEqual(len(c.calls), 1)

    def test_no_key_skips(self):
        with mock.patch.dict(os.environ, {}, clear=True):
            msg = advise.run([J("사람인", "1")], {}, TODAY, self.path)
        self.assertIn("꺼짐", msg)

    def test_prune(self):
        done = {"사람인:1": {"seen": "2026-11-01"}, "사람인:2": {"seen": "2026-12-01"}, "사람인:3": {"seen": "2026-10-01"}}
        out = advise.prune(done, {"사람인:3"}, TODAY)
        self.assertEqual(set(out), {"사람인:2", "사람인:3"})
        self.assertEqual(out["사람인:3"]["seen"], "2026-12-20")


if __name__ == "__main__":
    unittest.main()
