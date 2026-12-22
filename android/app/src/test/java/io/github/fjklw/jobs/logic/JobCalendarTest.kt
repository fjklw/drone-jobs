package io.github.fjklw.jobs.logic

import io.github.fjklw.jobs.data.Job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class JobCalendarTest {
    private fun job(key: String, company: String = "가", end: String = "2026-12-31", by: String = "기업", new: Boolean = false) =
        Job(key, "제목", company, end = end, matchedBy = by, isNew = new)

    @Test fun interestKeepsCompaniesInstitutesAndStarred() {
        val rows = listOf(job("1"), job("2", by = "기관"), job("3", by = "검색어"), job("4", by = "검색어"), job("5", by = ""))
        val f = Filter(interestOnly = true)
        assertEquals(listOf("1", "2"), rows.applyFilter(f).map { it.key })
        assertEquals(listOf("1", "2", "4"), rows.applyFilter(f, setOf("4")).map { it.key })
        assertEquals(5, rows.applyFilter(Filter()).size)
        assertFalse(f.active)                       // '필터 적용 중' 안내에는 넣지 않는다
    }

    @Test fun starredStillObeysOtherFilters() {
        val rows = listOf(job("1", by = "검색어"))
        assertEquals(0, rows.applyFilter(Filter(interestOnly = true, newOnly = true), setOf("1")).size)
    }

    @Test fun deadlineCellsOrderAndSkipAlwaysOpen() {
        val rows = listOf(job("a", "(주)나"), job("b", "㈜가"), job("c", "하", new = true), job("d", "파"), job("e", end = ""), job("f", end = "2027-01-02"))
        val m = rows.byDeadline(setOf("d"))
        assertEquals(listOf("d", "c", "b", "a"), m.getValue("2026-12-31").map { it.key })
        assertEquals(setOf("2026-12-31", "2027-01-02"), m.keys)
    }

    @Test fun companyNameWithoutLegalForm() {
        assertEquals("니어스랩", shortCompany("(주)니어스랩"))
        assertEquals("한화 글로벌부문", shortCompany("㈜한화 글로벌부문"))
    }
}
