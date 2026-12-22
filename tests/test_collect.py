"""수집처가 막혔을 때: 연속 접속 실패 → 건너뜀, 지난 목록 이어 받기"""
import json
import tempfile
import unittest
from datetime import date
from pathlib import Path
from unittest import mock

import requests

from jobs import config, main
from jobs.models import Job

ROOT = Path(__file__).resolve().parent.parent
CFG = config.load(ROOT / "검색설정.txt")
TODAY = date(2026, 12, 20)


def fake_saramin(word, today, pages=2):
    return [Job(source="사람인", id=word, title=f"{word} 엔지니어", company="(주)가", url="u")]


class Down(unittest.TestCase):
    def test_skip_after_connection_failures(self):
        calls = []

        def dead(word, today, pages=2):
            calls.append(word)
            raise requests.ConnectTimeout("timed out")

        with mock.patch.object(main.saramin, "search", fake_saramin), \
             mock.patch.object(main.jobkorea, "search", dead), \
             mock.patch.object(main.alio, "search", lambda w, t: []), \
             mock.patch.object(main, "COMPANY_SOURCES", []):
            t = main.Tally()
            raw = main.collect(CFG, TODAY, t)
        self.assertEqual(len(calls), main.DOWN_AFTER)          # 세 번 실패 뒤로는 부르지 않음
        self.assertIn("잡코리아", t.down)
        self.assertGreater(t.skipped["잡코리아"], 10)
        self.assertTrue(raw)                                   # 사람인은 그대로 수집
        self.assertIn("건너뜀", t.status({})["잡코리아"])

    def test_other_errors_do_not_trip(self):
        n = []

        def flaky(word, today, pages=2):
            n.append(word)
            raise ValueError("parse")

        with mock.patch.object(main.saramin, "search", fake_saramin), \
             mock.patch.object(main.jobkorea, "search", flaky), \
             mock.patch.object(main.alio, "search", lambda w, t: []), \
             mock.patch.object(main, "COMPANY_SOURCES", []):
            t = main.Tally()
            main.collect(CFG, TODAY, t)
        self.assertNotIn("잡코리아", t.down)
        self.assertGreater(len(n), main.DOWN_AFTER)


class Carry(unittest.TestCase):
    def test_carry_over(self):
        prev = {"today": "2026-12-19", "jobs": [
            {"key": "잡코리아:1", "title": "드론 SW", "company": "(주)나", "url": "j1", "source": "잡코리아",
             "end": "2026-12-31", "groups": ["드론"], "roles": ["SW·임베디드"], "alt": []},
            {"key": "잡코리아:2", "title": "지난 공고", "company": "(주)다", "url": "j2", "source": "잡코리아",
             "end": "2026-12-01", "groups": ["드론"], "roles": [], "alt": []},
            {"key": "잡코리아:3", "title": "방산 영업", "company": "㈜라", "url": "j3", "source": "잡코리아",
             "end": "", "groups": ["방산"], "roles": [], "alt": []},
            {"key": "잡코리아:4", "title": "오래 못 본 공고", "company": "바", "url": "j4", "source": "잡코리아",
             "end": "", "lastSeen": "2026-12-10", "groups": ["드론"], "roles": [], "alt": []},
            {"key": "사람인:9", "title": "사라진 공고", "company": "마", "url": "s9", "source": "사람인",
             "end": "", "groups": ["방산"], "roles": [], "alt": []},
        ]}
        today_jobs = [Job(source="사람인", id="5", title="[라] 방산 영업", company="(주)라", url="s5")]
        with tempfile.TemporaryDirectory() as d:
            p = Path(d) / "jobs.json"
            p.write_text(json.dumps(prev, ensure_ascii=False), encoding="utf-8")
            t = main.Tally()
            t.down.add("잡코리아")
            with mock.patch.object(main, "APP_DATA", p):
                out = main.carry_over(today_jobs, t, TODAY)
        keys = {j.key for j in out}
        self.assertIn("잡코리아:1", keys)          # 이어 받음
        self.assertNotIn("잡코리아:2", keys)       # 마감 지남
        self.assertNotIn("잡코리아:4", keys)       # 7일 넘게 확인 못 함
        self.assertNotIn("사람인:9", keys)         # 정상 수집처는 오늘 결과만
        self.assertEqual(next(j for j in out if j.key == "잡코리아:1").last_seen, "2026-12-19")
        self.assertEqual(today_jobs[0].alt[0]["key"], "잡코리아:3")   # 같은 공고면 링크만
        self.assertEqual(t.carried, {"잡코리아": 1})



    def test_single_call_source_failure_is_carried(self):
        """한화처럼 요청이 한 번뿐인 곳은 한 번 실패로도 0건 → 지난 목록 유지"""
        prev = {"today": "2026-12-19", "jobs": [
            {"key": "한화:7", "title": "레이더 SW", "company": "한화시스템", "url": "h7", "source": "한화",
             "end": "", "groups": ["방산"], "roles": [], "alt": [{"source": "사람인", "url": "s"}]}]}
        with tempfile.TemporaryDirectory() as d:
            p = Path(d) / "jobs.json"
            p.write_text(json.dumps(prev, ensure_ascii=False), encoding="utf-8")
            t = main.Tally()
            t.bad("한화", "목록", requests.ConnectTimeout("x"))
            with mock.patch.object(main, "APP_DATA", p), mock.patch.object(main, "SEEN", Path(d) / "seen.json"):
                out = main.carry_over([], t, TODAY)
                first = main.mark_new(out, TODAY)          # 예전엔 alt 에 key 가 없어 KeyError
        self.assertEqual([j.key for j in out], ["한화:7"])
        self.assertIn("한화:7", first)
        self.assertIn("지난 목록 1건 유지", t.status({})["한화"])


class Retry(unittest.TestCase):
    def check(self, data):
        with tempfile.TemporaryDirectory() as d:
            p = Path(d) / "jobs.json"
            if data is not None:
                p.write_text(json.dumps(data, ensure_ascii=False), encoding="utf-8")
            with mock.patch.object(main, "APP_DATA", p):
                return main.needs_retry(date(2026, 12, 22))

    def test_needs_retry(self):
        ok = {"사람인": "공고 300건 (검색 결과 2500건)", "AI 분석": "꺼짐 (ANTHROPIC_API_KEY 없음) · 분석된 공고 0건"}
        self.assertFalse(self.check({"updated": "2026-12-22 08:40", "status": ok}))
        self.assertTrue(self.check({"updated": "2026-12-21 08:40", "status": ok}))      # 오늘 아침 수집 없음
        self.assertTrue(self.check(None))
        down = dict(ok, 사람인="공고 279건 (검색 결과 0건) · 접속 안 됨 → 검색 74개 건너뜀, 지난 목록 232건 유지")
        self.assertTrue(self.check({"updated": "2026-12-22 13:10", "status": down}))
        fail = dict(ok, 한화="공고 20건 (검색 결과 0건) · 실패 1: 목록 · 지난 목록 20건 유지")
        self.assertTrue(self.check({"updated": "2026-12-22 13:10", "status": fail}))


if __name__ == "__main__":
    unittest.main()
