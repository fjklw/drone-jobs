"""요령집 변환·회사 매칭"""
import json
import tempfile
import unittest
from pathlib import Path

from jobs import guide
from jobs.models import Job


class GuideTest(unittest.TestCase):
    def test_load_write_match(self):
        with tempfile.TemporaryDirectory() as d:
            f = Path(d) / "md"
            f.mkdir()
            (f / "공통_경력이직.md").write_text("## 경력기술서\n- 성과는 숫자로", encoding="utf-8")
            (f / "분야_방산.md").write_text("## 보안\n- 신원조사", encoding="utf-8")
            (f / "직무_SW·임베디드.md").write_text("## 스펙\n- C/C++", encoding="utf-8")
            (f / "회사_한화시스템.md").write_text("별칭: 한화시스템, Hanwha Systems\n확인: 2026-12-20\n\n## 전형\n- 서류", encoding="utf-8")
            (f / "메모.md").write_text("무시", encoding="utf-8")
            g = guide.load(f)
            self.assertEqual(g.common[0][0], "경력이직")
            self.assertIn("SW·임베디드", g.roles)
            self.assertEqual(g.companies[0].checked, "2026-12-20")
            self.assertTrue(g.companies[0].text.startswith("## 전형"))
            self.assertEqual(g.company_of("한화시스템(주)"), "한화시스템")
            self.assertEqual(g.company_of("한화시스템 구미사업장"), "한화시스템")
            self.assertEqual(g.company_of("한화시스템즈코리아"), "")
            tags = guide.tag([Job(source="한화", id="1", title="t", company="Hanwha Systems", url="u")], g)
            self.assertEqual(tags, {"한화:1": "한화시스템"})
            out = guide.write(g, Path(d) / "guide.json")
            data = json.loads(out.read_text(encoding="utf-8"))
            self.assertEqual(data["companies"][0]["names"], ["한화시스템", "Hanwha Systems"])

    def test_real_folder_parses(self):
        g = guide.load(Path(__file__).resolve().parent.parent / "지원요령")
        for c in g.companies:
            self.assertTrue(c.text, c.name)
            self.assertNotIn("**", c.text, c.name)        # 앱 렌더러가 못 그리는 문법


if __name__ == "__main__":
    unittest.main()
