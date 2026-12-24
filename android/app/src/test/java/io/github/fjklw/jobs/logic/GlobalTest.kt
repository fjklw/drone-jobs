package io.github.fjklw.jobs.logic

import io.github.fjklw.jobs.data.AppJson
import io.github.fjklw.jobs.data.CheckState
import io.github.fjklw.jobs.data.Job
import io.github.fjklw.jobs.data.JobsFile
import io.github.fjklw.jobs.ui.shortLocation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** 해외 탭: jobs-global.json 읽기, 국적 요건·나라 필터, 알림 */
class GlobalTest {
    private val today = LocalDate.of(2026, 12, 24)

    private fun job(key: String, restrict: String = "", countries: List<String> = listOf("미국"), location: String = "") =
        Job(key = key, title = "Engineer $key", company = "Co", restrict = restrict, countries = countries, location = location,
            groups = listOf("드론"), roles = listOf("SW·임베디드"))

    @Test fun `빈 값을 뺀 해외 json 도 읽힘`() {
        val text = """{"schema":1,"today":"2026-12-24","jobs":[
            {"key":"Zipline:a-1","title":"Software Engineer","company":"Zipline","countries":["미국","원격"],"visa":"안 함"},
            {"key":"Anduril Industries:b-2","title":"GNC Engineer","company":"Anduril Industries","restrict":"미국 국적 필요"}]}"""
        val f = AppJson.decodeFromString<JobsFile>(text)
        assertEquals(2, f.jobs.size)
        assertEquals(listOf("미국", "원격"), f.jobs[0].countries)
        assertEquals("안 함", f.jobs[0].visa)
        assertEquals("", f.jobs[0].end)
        assertTrue(f.jobs[0].isOpen())
        assertEquals("미국 국적 필요", f.jobs[1].restrict)
    }

    @Test fun `국적 요건 없는 것만 + ☆ 은 남김`() {
        val rows = listOf(job("a"), job("b", restrict = "미국 국적 필요"), job("c", restrict = "영국 보안인가 필요"))
        val f = Filter(openOnly = true)
        assertEquals(listOf("a"), rows.applyFilter(f).map { it.key })
        assertEquals(listOf("a", "c"), rows.applyFilter(f, setOf("c")).map { it.key })
        assertEquals(3, rows.applyFilter(Filter()).size)
        assertEquals(false, f.active)       // 위쪽 칩이라 '필터 적용 중' 띠에 넣지 않음
    }

    @Test fun `나라 필터와 해제`() {
        val rows = listOf(job("a", countries = listOf("독일")), job("b", countries = listOf("미국", "원격")), job("c", countries = emptyList()))
        val f = Filter(openOnly = true, countries = setOf("독일", "원격"))
        assertEquals(listOf("a", "b"), rows.applyFilter(f).map { it.key })
        assertTrue(f.active)
        assertEquals(Filter(openOnly = true), f.cleared())
        assertEquals(1, rows.applyFilter(Filter(query = "독일")).size)    // 검색에 나라 이름도 들어감
    }

    @Test fun `해외 새 공고 알림은 요건 있는 공고를 빼고 제목에 해외`() {
        val st = CheckState(seeded = true, seen = emptyMap(), sent = emptyMap())
        val rows = listOf(job("a"), job("b", restrict = "미국 국적 필요"))
        val r = plan(rows, emptyMap(), AlertRule(), st, today, global = true)
        assertEquals(1, r.notices.size)
        assertEquals("새 해외 채용 공고 1건", r.notices[0].title)
        assertTrue(r.notices[0].global)
        assertEquals(listOf("a|new"), r.notices[0].ids)
        val all = plan(rows, emptyMap(), AlertRule(openOnly = false), st, today, global = true)
        assertEquals(2, all.notices[0].ids.size)
    }

    @Test fun `국내 알림은 그대로`() {
        val st = CheckState(seeded = true, seen = emptyMap(), sent = emptyMap())
        val r = plan(listOf(job("a", countries = emptyList())), emptyMap(), AlertRule(), st, today)
        assertEquals("새 채용 공고 1건", r.notices[0].title)
        assertEquals(false, r.notices[0].global)
    }

    @Test fun `카드 근무지 줄`() {
        assertEquals("미국 · Costa Mesa 외 1곳",
            shortLocation(job("a", location = "Costa Mesa, California, United States; Atlanta, Georgia")))
        assertEquals("호주·일본", shortLocation(job("b", countries = listOf("호주", "일본"))))
        assertEquals("대전", shortLocation(Job(key = "k", title = "t", company = "c", location = "대전")))
    }

    @Test fun `중국 공고는 중국어 번역 질문`() {
        val cn = claudePrompt(job("c", countries = listOf("중국")), null, global = true)
        assertTrue(cn.contains("중국어 공고") && cn.contains("Z 비자"))
        val us = claudePrompt(job("u"), null, global = true)
        assertTrue(us.contains("영문 공고") && !us.contains("중국어"))
    }
}
