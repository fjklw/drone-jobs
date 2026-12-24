package io.github.fjklw.jobs.logic

import io.github.fjklw.jobs.data.CheckState
import io.github.fjklw.jobs.data.Job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TranslateTest {
    @Test fun `번역할 언어 고르기`() {
        assertEquals("en", sourceLang("Senior GNC Engineer"))
        assertEquals("zh", sourceLang("无人机结构工程师（2027届校招）"))
        assertEquals("de", sourceLang("Werkstudent Mechanical Engineering (m/w/d)"))
        assertEquals("fr", sourceLang("Ingénieur systèmes"))
        assertNull(sourceLang("드론 비행제어 연구원"))
        assertNull(sourceLang(""))
    }

    @Test fun `api 나누기`() {
        assertEquals(ApiRef("feishu", "iwpirwbutbu.jobs.feishu.cn", "7675"), parseApi("feishu:iwpirwbutbu.jobs.feishu.cn:7675"))
        assertEquals(ApiRef("ashby", "brinc", "83bb-1"), parseApi("ashby:brinc:83bb-1"))
        assertNull(parseApi("greenhouse:anduril"))
        assertNull(parseApi(""))
    }

    @Test fun `회사 채용 페이지 응답 → 본문 줄`() {
        // Greenhouse 는 HTML 이 한 번 더 escape 돼 있음
        val gh = """{"content":"&lt;h3&gt;About&lt;/h3&gt;&lt;p&gt;We build drones.&lt;/p&gt;&lt;ul&gt;&lt;li&gt;C++&lt;/li&gt;&lt;li&gt;ROS&lt;/li&gt;&lt;/ul&gt;"}"""
        assertEquals(listOf("About", "We build drones.", "C++", "ROS"), greenhouseBody(gh))
        val lever = """{"descriptionPlain":"Intro line\n\nSecond","lists":[{"text":"Requirements:","content":"<li>5 years</li><li>GNC</li>"}],"additionalPlain":"EEO"}"""
        assertEquals(listOf("Intro line", "Second", "Requirements:", "• 5 years", "• GNC", "EEO"), leverBody(lever))
        val ashby = """{"data":{"jobPosting":{"id":"x","descriptionHtml":"<p>Hello</p><p>World</p>"}}}"""
        assertEquals(listOf("Hello", "World"), ashbyBody(ashby))
        val fs = """{"code":0,"data":{"job_post_detail":{"description":"1. 设计\n2. 测试","requirement":"本科"}}}"""
        assertEquals(listOf("1. 设计", "2. 测试", "本科"), feishuBody(fs))
        val zy = """{"Data":[{"Id":"a","Duty":"x"},{"Id":"b","Duty":"职责\n一","Require":"要求"}]}"""
        assertEquals(listOf("职责", "一", "要求"), zhiyeBody(zy, "b"))
        assertNull(zhiyeBody(zy, "c"))
        val xml = """<?xml version="1.0"?><workzag-jobs><position><id>7</id><jobDescriptions><jobDescription><name>Tasks</name>""" +
            """<value><![CDATA[<ul><li>Fly</li></ul>]]></value></jobDescription></jobDescriptions></position></workzag-jobs>"""
        assertEquals(listOf("Tasks", "Fly"), personioBody(xml, "7"))
        assertNull(personioBody(xml, "8"))
    }

    @Test fun `본문 길이 제한`() {
        val many = List(MAX_BODY_LINES + 5) { "line $it" }.capped()
        assertEquals(MAX_BODY_LINES + 1, many.size)
        assertTrue(many.last().contains("생략"))
    }

    private fun job(key: String, title: String) = Job(key = key, title = title, company = "Co", countries = listOf("미국"))

    @Test fun `번역한 제목으로도 검색`() {
        val rows = listOf(job("a", "Flight Test Engineer"), job("b", "Accountant"))
        val ko = mapOf("Flight Test Engineer" to "비행 시험 엔지니어")
        assertEquals(listOf("a"), rows.applyFilter(Filter(query = "비행"), extra = { ko[it.title].orEmpty() }).map { it.key })
        assertEquals(listOf("a"), rows.applyFilter(Filter(query = "flight")).map { it.key })
    }

    @Test fun `해외 새 공고 알림은 한국어 제목, 검색어는 원문·번역 둘 다`() {
        val rows = listOf(job("a", "Autonomy Engineer"), job("b", "Sales Lead"))
        val ko = mapOf("Autonomy Engineer" to "자율 비행 엔지니어", "Sales Lead" to "영업 리드")
        val state = CheckState(seeded = true, seen = emptyMap(), sent = emptyMap())
        val byKo = plan(rows, emptyMap(), AlertRule(words = "자율"), state, LocalDate.of(2026, 12, 24), global = true, ko = ko)
        assertEquals(1, byKo.notices.size)
        assertTrue(byKo.notices[0].lines[0].contains("자율 비행 엔지니어"))
        val byEn = plan(rows, emptyMap(), AlertRule(words = "autonomy"), state, LocalDate.of(2026, 12, 24), global = true, ko = ko)
        assertEquals(1, byEn.notices.size)
    }

    @Test fun `직무 용어집 제목`() {
        assertEquals("현장 배치 엔지니어", glossaryTitle("Forward Deployed Engineer"))
        assertEquals("시니어 미션 소프트웨어 엔지니어", glossaryTitle("Senior Mission Software Engineer"))
        assertEquals("GNC 엔지니어 II", glossaryTitle("GNC Engineer II"))
        assertEquals("엔지니어링 디렉터", glossaryTitle("Director of Engineering"))
        assertEquals("공급망 매니저, 추진", glossaryTitle("Supply Chain Manager, Propulsion"))
        assertEquals("비행 시험 엔지니어 - 대드론", glossaryTitle("Flight Test Engineer - Counter-UAS"))
        assertNull(glossaryTitle("Senior Wastewater Technician"))        // 모르는 낱말 → 기계 번역
        assertEquals("드론 구조 엔지니어", glossaryTitle("无人机结构工程师"))
        assertEquals("시니어" to "Wastewater Technician", splitLevel("Senior Wastewater Technician"))
        assertEquals(null to "Wastewater Technician", splitLevel("Wastewater Technician"))
    }

    @Test fun `중국어 직무 용어집`() {
        assertEquals("하드웨어 엔지니어", glossaryTitle("硬件工程师"))
        assertEquals("납품 운영·유지보수 엔지니어", glossaryTitle("交付运维工程师"))
        assertEquals("드론 구조 엔지니어 (2027년 졸업 신입 공채)", glossaryTitle("无人机结构工程师（2027届校招）"))
        assertEquals("제품 매니저 (대드론 분야)", glossaryTitle("产品经理（反无方向）"))
        assertEquals("AI 알고리즘 엔지니어", glossaryTitle("AI算法工程师"))
        assertNull(glossaryTitle("本体引擎工程师"))       // 모르는 낱말 → 기계 번역
    }
}
