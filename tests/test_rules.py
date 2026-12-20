"""분류·날짜 규칙 회귀 테스트:  python -m unittest discover -s tests"""
import unittest
from datetime import date
from pathlib import Path

from jobs import config
from jobs.models import Job, norm_company, norm_title
from jobs.sources._dates import md_to_iso, yymmdd_to_iso
from jobs.notify import build, wanted

ROOT = Path(__file__).resolve().parent.parent
CFG = config.load(ROOT / "검색설정.txt")


def job(title, company="(주)테스트", sector="", source="사람인"):
    return Job(source=source, id="1", title=title, company=company, url="u", sector=sector)


class Classify(unittest.TestCase):
    def keep(self, title, company="(주)테스트", public=False):
        j = job(title, company)
        return CFG.classify(j, public=public), j

    def test_keywords(self):
        ok, j = self.keep("드론 비행제어 SW 엔지니어")
        self.assertTrue(ok)
        self.assertIn("드론", j.groups)
        self.assertIn("제어·항법", j.roles)

    def test_words_inside_other_words_are_ignored(self):
        for t in ("한국방송 PD 채용", "주식 트레이더 모집", "방산시장 매장 직원", "팽성 함정리 요양보호사",
                  "전자전공 생산직 사원", "전자전문 기업 영업"):
            self.assertFalse(self.keep(t)[0], t)
        for t, c in (("계약직 직원 채용 공고", "강진 군수 산업협동조합"), ("경리 모집", "완도군수산업협동조합")):
            self.assertFalse(self.keep(t, c)[0], c)
        self.assertTrue(self.keep("군수산업 원가관리")[0])
        for t in ():
            self.assertFalse(self.keep(t)[0], t)

    def test_acronym_word_boundary(self):
        self.assertTrue(self.keep("UAV 체계 엔지니어")[0])
        self.assertFalse(self.keep("GUAM 지사 영업")[0])   # 'UAM' 이 낱말 속에 있음

    def test_sector_text_alone_does_not_match(self):
        j = job("해외영업 담당", sector="드론, 항공기")
        self.assertFalse(CFG.classify(j))

    def test_company_list(self):
        self.assertTrue(self.keep("경영지원 매니저", "(주)니어스랩")[0])
        self.assertTrue(self.keep("총무", "주식회사 파블로항공 창원1사업장")[0])
        self.assertFalse(self.keep("요양보호사", "풍산공원묘원")[0])          # 풍산 ≠ 풍산공원묘원
        self.assertTrue(self.keep("사내변호사", "(주)풍산")[0])

    def test_company_needing_keyword(self):
        self.assertFalse(self.keep("객실승무원 모집", "대한항공")[0])         # 대한항공* → 검색어 필요
        ok, j = self.keep("항공우주 무인기 조작사", "대한항공")
        self.assertTrue(ok)
        self.assertIn("항공우주", j.groups)

    def test_public_orgs(self):
        ok, j = self.keep("2027 박사후연구원", "한국항공우주연구원", public=True)
        self.assertTrue(ok)
        self.assertIn("공공·연구기관", j.groups)
        self.assertFalse(self.keep("전공의 모집", "전남대학교병원", public=True)[0])
        self.assertTrue(self.keep("드론자격센터 기간제", "한국교통안전공단", public=True)[0])

    def test_exclude(self):
        self.assertFalse(self.keep("드론 피트니스 트레이너")[0])
        self.assertFalse(self.keep("[해병대군수단복지관] 파트 조리원 급구")[0])


class Norm(unittest.TestCase):
    def test_company(self):
        self.assertEqual(norm_company("(주) 휴니드테크놀러지스"), norm_company("㈜휴니드테크놀러지스"))
        self.assertEqual(norm_company("루미르 주식회사"), "루미르")

    def test_title(self):
        self.assertEqual(norm_title("[니어스랩] 드론 SW 개발자 (경력)"), norm_title("드론 SW 개발자"))


class Dates(unittest.TestCase):
    def test_md(self):
        t = date(2026, 12, 19)
        self.assertEqual(md_to_iso(1, 5, t), "2027-01-05")
        self.assertEqual(md_to_iso(12, 31, t), "2026-12-31")
        self.assertEqual(md_to_iso(12, 1, t), "2026-12-01")   # 조금 지난 날은 올해 그대로 (마감 지남 → 제외됨)
        self.assertEqual(md_to_iso(2, 30, t), "")

    def test_yymmdd(self):
        self.assertEqual(yymmdd_to_iso("26.12.24"), "2026-12-24")
        self.assertEqual(yymmdd_to_iso("26/12/19"), "2026-12-19")
        self.assertEqual(yymmdd_to_iso("채용시"), "")


class Notify(unittest.TestCase):
    rows = [
        {"key": "a", "title": "드론 SW", "company": "A", "isNew": True, "groups": ["드론"], "roles": ["SW·임베디드"], "end": "2026-12-30"},
        {"key": "b", "title": "방산 영업", "company": "B", "isNew": True, "groups": ["방산"], "roles": ["영업·사업"], "end": ""},
        {"key": "c", "title": "옛 공고", "company": "C", "isNew": False, "groups": ["드론"], "roles": [], "end": "2026-12-21",
         "url": "u"},
    ]

    def test_new_all_when_no_prefs(self):
        msgs = build(self.rows, {}, {}, date(2026, 12, 19))
        self.assertEqual(msgs[0][0], ["a|new", "b|new"])

    def test_filters_and_dedupe(self):
        self.assertTrue(wanted(self.rows[0], {"groups": ["드론"], "words": ["sw"]}))
        self.assertFalse(wanted(self.rows[1], {"groups": ["드론"]}))
        self.assertEqual(build(self.rows, {}, {"a|new": "x", "b|new": "x"}, date(2026, 12, 19)), [])

    def test_starred_deadline(self):
        prefs = {"starred": {"c": {"title": "옛 공고", "company": "C", "end": "2026-12-21"}}}
        msgs = build(self.rows, prefs, {"a|new": "x", "b|new": "x"}, date(2026, 12, 19))
        self.assertEqual(msgs[0][1]["title"], "[마감 D-2] C")
        self.assertEqual(build(self.rows, prefs, {"a|new": "x", "b|new": "x"}, date(2026, 12, 15)), [])


if __name__ == "__main__":
    unittest.main()
