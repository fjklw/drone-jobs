package io.github.fjklw.jobs.logic

import io.github.fjklw.jobs.data.Alt
import io.github.fjklw.jobs.data.Job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test fun analyzableSources() {
        assertTrue(Job("a", "t", "c", source = "사람인").canAnalyze())
        assertFalse(Job("b", "t", "c", source = "잡코리아").canAnalyze())
        assertTrue(Job("c", "t", "c", source = "잡코리아", alt = listOf(Alt("한화", "u"))).canAnalyze())
        assertFalse(Job("d", "t", "c", source = "회사 채용 사이트").canAnalyze())
    }
}
