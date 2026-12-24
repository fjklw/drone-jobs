"""해외 공고 규칙 (jobs/overseas.py · 해외설정.txt): 근무 국가, 국적·보안인가·비자 요건, 경력, 분류"""
import dataclasses
import json
import tempfile
import unittest
from datetime import date, datetime
from pathlib import Path

from jobs.sources.ats import plain
from jobs import config, export_json, overseas
from jobs.models import Job

ROOT = Path(__file__).resolve().parent.parent
CFG = config.load(ROOT / "해외설정.txt")
TODAY = date(2026, 12, 24)


class Countries(unittest.TestCase):
    def test_locations(self):
        f = overseas.countries_of
        self.assertEqual(f("Costa Mesa, California, United States"), ["미국"])
        self.assertEqual(f("Costa Mesa, CA"), ["미국"])
        self.assertEqual(f("Sydney, New South Wales, Australia; Tokyo, Japan"), ["호주", "일본"])
        self.assertEqual(f("Seoul, Republic of Korea"), ["한국"])
        self.assertEqual(f("Munich - Berlin - London - Paris"), ["독일", "영국", "프랑스"])
        self.assertEqual(f("Auckland, NZ"), ["뉴질랜드"])
        self.assertEqual(f("Weiterstadt"), ["독일"])
        self.assertEqual(f("Remote - US"), ["미국", "원격"])
        self.assertEqual(f("Anywhere in the world"), ["원격"])
        self.assertEqual(f(""), [])

    def test_hints(self):
        self.assertEqual(overseas.countries_of("Los Angeles", ["US"]), ["미국"])
        self.assertEqual(overseas.countries_of("Bristol Office", ["United Kingdom"]), ["영국"])

    def test_no_false_us(self):
        # 'us' 가 다른 낱말 속에 있으면 미국이 아님
        self.assertEqual(overseas.countries_of("Bonus Campus, Toulouse"), ["프랑스"])


class Restriction(unittest.TestCase):
    r = staticmethod(overseas.restriction)

    def test_us_citizen_and_clearance(self):
        self.assertEqual(self.r("Must be a U.S. Person (U.S. Citizen or Permanent Resident)."), "미국 국적 필요")
        self.assertEqual(self.r("Eligible to obtain and maintain an active U.S. Secret security clearance."), "미국 보안인가 필요")
        self.assertEqual(self.r("US Citizenship is required. Active U.S. Top Secret SCI clearance."), "미국 국적·보안인가 필요")

    def test_plural_and_german(self):
        self.assertEqual(self.r("Applicants must be U.S. persons as defined by ITAR."), "미국 국적 필요")
        self.assertEqual(self.r("Ability to obtain and hold any required TS/SCI security clearances"), "보안인가 필요")
        self.assertEqual(self.r("Eligibility for SÜ2 clearance and a valid German work permit"), "독일 보안인가 필요")
        self.assertEqual(self.r("Eine Ü2 ist von Vorteil"), "")

    def test_heading_after_requirement(self):
        # 줄바꿈 다음 제목 'Nice to Have' 는 앞 문장을 '있으면 좋음'으로 만들지 않음
        text = plain("<ul><li>Eligibility to work with export-controlled data as a U.S. person</li></ul>"
                     "<h3>Nice to Have</h3><p>Rust</p>")
        self.assertEqual(self.r(text), "미국 국적 필요")
        # 다른 목록 항목의 'citizen' 과 엮지 않음
        self.assertEqual(self.r(plain("<li>You must be enrolled</li><li>Valid work permit (citizenship or visa)</li>")), "")

    def test_other_countries(self):
        self.assertEqual(self.r("Ability to obtain and maintain an Australian Government NV2 security clearance."), "호주 보안인가 필요")
        self.assertEqual(self.r("Eligible to obtain and maintain UK Security Check (SC) clearance."), "영국 보안인가 필요")
        self.assertEqual(self.r("Fluency in Japanese and English. US or Japanese citizenship."), "일본 국적 필요")

    def test_allowed_list(self):
        t = ("Under these Regulations, you may be ineligible for this role if you do not hold citizenship of Australia, Japan, "
             "New Zealand, Switzerland, the European Union, or a country that is part of NATO, or if you hold ineligible dual citizenship.")
        self.assertEqual(self.r(t), "지정(호주·일본·뉴질랜드·스위스·EU·NATO) 국적 필요")
        self.assertEqual(self.r(t.replace("Japan,", "Japan, South Korea,")), "")   # 한국이 허용국이면 제한 아님

    def test_us_offices_only_clause(self):
        t = ("FOR CANDIDATES SEEKING TO WORK IN US OFFICES ONLY: To conform to ITAR, employees must be a U.S. citizen, "
             "lawful U.S. permanent resident.")
        self.assertEqual(self.r(t, ["뉴질랜드"]), "")
        self.assertEqual(self.r(t, ["미국"]), "미국 국적 필요")

    def test_preferred_is_not_required(self):
        self.assertEqual(self.r("- Existing or prior security clearance is preferred."), "")
        self.assertEqual(self.r("Active Secret clearance a plus. Must be a US citizen."), "미국 국적 필요")
        self.assertEqual(self.r('the clearance process for a German "Ü2" personal security clearance'), "독일 보안인가 필요")
        # 바로 뒤 'PREFERRED QUALIFICATIONS' 제목은 '있으면 좋음'이 아님
        self.assertEqual(self.r("Eligible to obtain and maintain an active U.S. Secret security clearance PREFERRED QUALIFICATIONS Experience"),
                         "미국 보안인가 필요")
        self.assertEqual(self.r("US Citizenship is required. Preferred: Python"), "미국 국적 필요")

    def test_not_restrictions(self):
        self.assertEqual(self.r("Manage customs clearance exceptions and broker KPIs."), "")
        self.assertEqual(self.r("transform U.S. and allied military capabilities with advanced technology"), "")
        self.assertEqual(self.r(""), "")


class China(unittest.TestCase):
    def test_restriction(self):
        r = overseas.restriction
        self.assertEqual(r("1、中国国籍，能通过政审；2、本科及以上"), "중국 국적·보안인가 필요")
        self.assertEqual(r("有保密资质者优先"), "")
        self.assertEqual(r("具有涉密项目经验"), "중국 보안인가 필요")
        self.assertEqual(r("本科及以上学历，3年以上经验"), "")

    def test_career_and_country(self):
        self.assertEqual(overseas.career("无人机结构工程师（2027届校招）"), "신입")
        self.assertEqual(overseas.career("资深软件项目经理"), "경력")
        self.assertEqual(overseas.career("算法实习生"), "인턴")
        self.assertEqual(overseas.career("嵌入式软件工程师"), "")
        self.assertEqual(overseas.countries_of("Shenzhen; Beijing"), ["중국"])
        self.assertEqual(overseas.countries_of("黄平县", ["CN"]), ["중국"])

    def test_city_and_title(self):
        from jobs.models import norm_title
        from jobs.sources.ats import _cn_city
        self.assertEqual(_cn_city("四川省·成都市"), "Chengdu")
        self.assertEqual(_cn_city("贵州省·黔东南苗族侗族自治州·黄平县"), "黄平县")
        # 한자 제목이 모두 빈 글자로 같아져 하나로 합쳐지던 문제
        self.assertNotEqual(norm_title("硬件工程师"), norm_title("嵌入式软件工程师"))

    def test_exclude_chinese(self):
        cfg = config.load(overseas.SETTINGS)
        self.assertFalse(cfg.classify(Job(source="x", id="1", title="财务BP（研发）", company="JOUAV", url="")))
        j = Job(source="x", id="2", title="飞控算法工程师", company="JOUAV", url="")
        self.assertTrue(cfg.classify(j))
        self.assertIn("제어·항법", j.roles)


class Visa(unittest.TestCase):
    def test_visa(self):
        self.assertEqual(overseas.visa("Zipline is unable to sponsor work visas for applicants to this position."), "안 함")
        self.assertEqual(overseas.visa("Eligible to work in the United States without sponsorship now or in the future."), "안 함")
        self.assertEqual(overseas.visa("Visa sponsorship is available for this role."), "지원")
        self.assertEqual(overseas.visa("We offer relocation and visa support."), "지원")
        self.assertEqual(overseas.visa("Great benefits."), "")


class Career(unittest.TestCase):
    def test_career(self):
        c = overseas.career
        self.assertEqual(c("2027 Software Engineering Intern"), "인턴")
        self.assertEqual(c("Senior Mechanical Engineer"), "경력")
        self.assertEqual(c("Avionics Engineer II - Design"), "경력")
        self.assertEqual(c("Production Technician I"), "신입")
        self.assertEqual(c("New Grad Software Engineer"), "신입")
        self.assertEqual(c("Marine Cost Engineer (Associate - Principal)"), "신입·경력")
        self.assertEqual(c("V&V Engineer"), "")
        self.assertEqual(c("I&T Engineer"), "")
        self.assertEqual(c("Robotics Engineer"), "")


def job(title, company, sector=""):
    return Job(source=company, id=title, title=title, company=company, url="u", sector=sector)


class Classify(unittest.TestCase):
    def test_company_all_jobs(self):
        j = job("Software Engineer", "Zipline")
        self.assertTrue(CFG.classify(j, extra=j.sector))
        self.assertEqual(j.groups, ["드론"])
        self.assertEqual(j.matched_by, "기업")
        self.assertIn("SW·임베디드", j.roles)

    def test_need_word_company(self):
        # 'Anduril Industries*' → 제목·부서에 분야 검색어가 있어야 수집
        self.assertFalse(CFG.classify(job("Supply Planner", "Anduril Industries", "Hardware Operations : Supply Chain")))
        j = job("Senior Software Engineer", "Anduril Industries", "Air Dominance & Strike : Mission Software Engineering")
        self.assertTrue(CFG.classify(j, extra=j.sector))
        self.assertIn("방산", j.groups)

    def test_need_word_company_abroad(self):
        # 미국 밖 지사 공고는 검색어가 없어도 받음 (Airbus 처럼 검색어로 찾아 오는 곳은 제외)
        a = job("Technical Program Manager, Korean Shipbuilding", "Anduril Industries")
        a.location = "Seoul, Republic of Korea"
        u = job("Technical Program Manager, Shipbuilding", "Anduril Industries")
        u.location = "Costa Mesa, California, United States"
        w = job("Assistant de direction (F/H)", "Airbus")
        w.id, w.location = "w", "Marseille, France"
        cfg = dataclasses.replace(CFG, sites=CFG.sites + [("Airbus", "workday:ag/wd3/Airbus")])
        out = overseas.tidy([(a, ""), (u, ""), (w, "")], cfg, TODAY)
        self.assertEqual([j.location for j in out], ["Seoul, Republic of Korea"])
        self.assertEqual(out[0].countries, ["한국"])

    def test_excluded(self):
        self.assertFalse(CFG.classify(job("Accounting Manager", "Neros Technologies")))
        self.assertFalse(CFG.classify(job("Senior Recruiter", "Skydio")))
        self.assertTrue(CFG.classify(job("RF Communications Engineer", "Skydio")))     # 'communications' 직군 제외에 걸리지 않음
        self.assertTrue(CFG.classify(job("Linux Driver Engineer", "Skydio")))

    def test_plural(self):
        j = job("Drones Test Pilot", "Rocket Lab")     # 'drone' 으로 'drones' 도 찾음
        self.assertTrue(CFG.classify(j, extra=j.sector))
        self.assertIn("드론", j.groups)

    def test_sites_listed(self):
        names = {c.name for c in CFG.companies}
        for company, spec in CFG.sites:
            self.assertIn(company, names, f"[채용 사이트] {company} 가 [분야] 기업 목록에 없음")
            self.assertIn(spec.split(":")[0], {"greenhouse", "lever", "ashby", "personio", "workday", "feishu", "zhiye"})


class Tidy(unittest.TestCase):
    def test_merge_same_title_locations(self):
        a = job("Staff Robotics Engineer", "Zipline")
        a.id, a.location = "1", "Sydney, New South Wales, Australia"
        b = job("Staff Robotics Engineer", "Zipline")
        b.id, b.location = "2", "Melbourne, Victoria, Australia"
        c = job("Staff Robotics Engineer", "Zipline")
        c.id, c.location = "3", "South San Francisco, California, United States"
        out = overseas.tidy([(a, "Must be an Australian citizen."), (b, ""), (c, "")], CFG, TODAY)
        self.assertEqual(len(out), 1)
        j = out[0]
        self.assertEqual(j.countries, ["호주", "미국"])
        self.assertEqual(len(j.alt), 2)
        self.assertEqual(j.restrict, "")          # 요건 없는 근무지가 있으면 숨기지 않음
        self.assertEqual(j.career, "경력")


class Export(unittest.TestCase):
    def test_compact_rows(self):
        j = job("Software Engineer", "Zipline")
        CFG.classify(j)
        j.countries, j.restrict = ["미국"], "미국 국적 필요"
        with tempfile.TemporaryDirectory() as d:
            p = Path(d) / "g.json"
            export_json.write([j], {}, {}, datetime(2026, 12, 24, 9), p, CFG, compact=True)
            r = json.loads(p.read_text(encoding="utf-8"))["jobs"][0]
        self.assertEqual(r["countries"], ["미국"])
        self.assertEqual(r["restrict"], "미국 국적 필요")
        self.assertNotIn("end", r)          # 빈 값은 뺌
        self.assertNotIn("isNew", r)
        self.assertIn("title", r)


if __name__ == "__main__":
    unittest.main()
