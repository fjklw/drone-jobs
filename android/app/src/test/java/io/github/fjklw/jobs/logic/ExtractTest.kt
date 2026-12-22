package io.github.fjklw.jobs.logic

import io.github.fjklw.jobs.data.Alt
import io.github.fjklw.jobs.data.Job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtractTest {
    // 사람인 상세 본문 모양 (실제 공고를 줄인 것)
    private val saramin = """
        채용공고 상세
        위성EGSE 시험계측장비 개발/수석채용
        모집분야
        위성EGSE 시험계측장비 개발
        📋 주요업무
        * 포지션 : 위성EGSE 시험계측장비 개발
        [담당업무]
        - 위성 EGSE(지상시험장비) 시스템 개발
        - 지상시험장비 설계 및 운영
        [필수자격]
        - 경력 10년 이상
        - EGSE, ATE Hardware 설계 경험 보유자
        ${'$'}우대사항${'$'}
        - 위성, 항공, 국방 분야 시험장비 개발 경험
        - MATLAB, LabVIEW 사용 가능자
        📋 근무조건
        - 주 5일
        📋 전형절차
        서류전형 → 1차면접 → 최종합격
    """.trimIndent()

    @Test fun sectionsFromSaramin() {
        val s = extractSections(saramin).associate { it.title to it.lines }
        assertEquals(listOf("포지션 : 위성EGSE 시험계측장비 개발", "위성 EGSE(지상시험장비) 시스템 개발", "지상시험장비 설계 및 운영"), s["주요 업무"])
        assertEquals(listOf("경력 10년 이상", "EGSE, ATE Hardware 설계 경험 보유자"), s["자격 요건"])
        assertEquals(2, s["우대 사항"]?.size)
        assertEquals(listOf("서류전형 → 1차면접 → 최종합격"), s["전형 절차"])
        assertFalse(s.values.flatten().contains("주 5일"))        // 근무조건은 섹션을 끊음
    }

    @Test fun hanwhaStyle() {
        val t = "[모집 단위] 레이더 SW\n주요 업무\n• 레이더 신호처리 SW 개발\n자격 요건\n• C/C++ 경력 3년 이상\n우대 사항\n• VxWorks 경험\n[전형 절차]\n서류전형 -> 면접전형"
        val s = extractSections(t).map { it.title }
        assertEquals(listOf("주요 업무", "자격 요건", "우대 사항", "전형 절차"), s)
        assertEquals(listOf("C++", "VxWorks"), findTerms(t))
    }

    @Test fun inlineHeadingsAndSkippedItems() {
        val t = "* 담당업무 : 화약류 제품 생산\n* 근무형태 : 2조 2교대\n* 우대조건\n- 인근 거주자\n" +
            "자격요건\n학력: 대졸\n연봉: 면접 후 결정\n전공하신 분\n전형절차\n서류 → 면접\n접수기간 : 12/31\n구분\n선발인원"
        val s = extractSections(t).associate { it.title to it.lines }
        assertEquals(listOf("화약류 제품 생산"), s["주요 업무"])
        assertEquals(listOf("인근 거주자"), s["우대 사항"])
        assertEquals(listOf("학력: 대졸", "전공하신 분"), s["자격 요건"])
        assertEquals(listOf("서류 → 면접"), s["전형 절차"])
    }

    @Test fun tableLayoutIsUnrolledByColumn() {
        val html = "<table><tr><th><b>모집부문</b></th><th>주요 업무 (이런 업무를 수행합니다)</th><th>자격요건</th><th>우대사항</th></tr>" +
            "<tr><td>마케팅</td><td>- 해외 전시 지원<br>- 보도자료 작성</td><td>- 경력 3년 이상</td><td>- 영어 능통</td></tr></table>" +
            "<p>전형절차</p><p>서류 → 면접</p>"
        val s = extractSections(htmlToText(html)).associate { it.title to it.lines }
        assertEquals(listOf("해외 전시 지원", "보도자료 작성"), s["주요 업무"])
        assertEquals(listOf("경력 3년 이상"), s["자격 요건"])
        assertEquals(listOf("영어 능통"), s["우대 사항"])
        assertEquals(listOf("서류 → 면접"), s["전형 절차"])
    }

    @Test fun ordinaryTableIsKept() {
        assertEquals("근무지\n서울", htmlToText("<table><tr><td>근무지</td></tr><tr><td>서울</td></tr></table>"))
    }

    @Test fun longLineIsNotHeading() {
        val s = extractSections("우대사항이 많은 회사입니다 정말로 많아요 많아요\n- 이건 아무 섹션도 아님")
        assertTrue(s.isEmpty())
    }

    @Test fun termsUseWordBoundary() {
        assertEquals(listOf("ROS"), findTerms("ROS 2 경험, PROSE 작성").filter { it == "ROS" })
        assertFalse("NX" in findTerms("ONNX 변환"))
        assertTrue("NX" in findTerms("NX, CATIA 사용"))
    }

    @Test fun htmlToTextKeepsLines() {
        assertEquals("자격요건\n경력 3년 & 이상", htmlToText("<script>x</script><div>자격요건</div><p>경력 3년&nbsp;&amp; 이상</p>"))
    }

    @Test fun extractTarget() {
        assertEquals("사람인" to "123", Job("사람인:123", "t", "c", source = "사람인").extractTarget())
        assertNull(Job("잡코리아:1", "t", "c", source = "잡코리아").extractTarget())
        assertEquals("한화" to "77", Job("잡코리아:1", "t", "c", source = "잡코리아",
            alt = listOf(Alt("한화", "u", "한화:77"))).extractTarget())
        assertNull(Job("잡코리아:1", "t", "c", source = "잡코리아", alt = listOf(Alt("사람인", "u"))).extractTarget())
        assertEquals("사람인" to "9", Job("사람인:9", "t", "c").extractTarget())        // ★ 사본: source 없음
        assertNull(Job("잡코리아:9", "t", "c").extractTarget())
    }

    @Test fun promptIncludesSections() {
        val j = Job("사람인:1", "드론 SW", "(주)가", url = "https://x", source = "사람인", career = "경력 3년↑")
        val p = parsePosting("자격요건\n- C++ 3년")
        val q = claudePrompt(j, p)
        assertTrue(q.contains("[공고 요점]") && q.contains("- C++ 3년") && q.contains("링크: https://x"))
        assertTrue(claudePrompt(j, null).contains("붙여 넣겠습니다"))
    }
}
