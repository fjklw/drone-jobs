package io.github.fjklw.jobs.logic

import io.github.fjklw.jobs.data.CompanyGuide
import io.github.fjklw.jobs.data.GuideFile
import io.github.fjklw.jobs.data.Job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GuideTest {
    @Test fun parsesHeadingsBulletsAndParagraphs() {
        val b = parseMd("## 전형 단계\n\n- 서류\n- 면접\n일반 문장\n### 작은 제목")
        assertEquals(
            listOf(MdBlock.Heading("전형 단계"), MdBlock.Bullet("서류"), MdBlock.Bullet("면접"),
                MdBlock.Para("일반 문장"), MdBlock.Heading("작은 제목")), b)
    }

    @Test fun findsUrlInSourceLine() {
        assertEquals("https://a.kr/x", firstUrl("채용 안내 — https://a.kr/x"))
        assertEquals("https://a.kr/y", firstUrl("(https://a.kr/y)."))
        assertEquals(null, firstUrl("주소 없음"))
    }

    @Test fun companyGuideFallsBackToName() {
        val g = GuideFile(companies = listOf(CompanyGuide(name = "한화시스템", names = listOf("한화시스템", "Hanwha Systems"))))
        assertEquals("한화시스템", g.companyFor(Job("x", "t", "c", guide = "한화시스템"))?.name)
        assertEquals("한화시스템", g.companyFor(Job("사람인:1", "t", "한화시스템(주)"))?.name)   // ★ 사본
        assertNull(g.companyFor(Job("사람인:2", "t", "한화시스템즈코리아")))
        assertNull(g.companyFor(Job("사람인:3", "t", "")))
    }
}
