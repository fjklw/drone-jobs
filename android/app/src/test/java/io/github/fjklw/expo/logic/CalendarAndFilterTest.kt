package io.github.fjklw.expo.logic

import io.github.fjklw.expo.data.Event
import io.github.fjklw.jobs.data.UpdateChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class CalendarAndFilterTest {
    private fun ev(name: String, start: String, end: String, venue: String = "코엑스", tags: List<String> = emptyList()) =
        Event(key = name, name = name, start = start, end = end, venue = venue, tags = tags)

    @Test fun `2026년 12월은 일요일 시작 5주`() {
        val weeks = monthWeeks(YearMonth.of(2026, 12))
        assertEquals(LocalDate.of(2026, 11, 29), weeks.first())
        assertEquals(5, weeks.size)
    }

    @Test fun `겹치는 일정은 다른 줄, 안 겹치면 같은 줄`() {
        val ws = LocalDate.of(2026, 11, 29)   // 일
        val a = ev("a", "2026-11-25", "2026-12-01")   // 지난주부터 이어짐 → c0=0..c1=2
        val b = ev("b", "2026-12-01", "2026-12-03")   // c2..c4 → a 와 겹침
        val c = ev("c", "2026-12-04", "2026-12-05")   // c5..c6 → a 줄에 들어감
        val w = layoutWeek(ws, listOf(c, b, a))
        val byName = w.bars.associateBy { it.event.name }
        assertEquals(0, byName["a"]!!.lane); assertTrue(byName["a"]!!.continuesLeft)
        assertEquals(1, byName["b"]!!.lane)
        assertEquals(0, byName["c"]!!.lane)
        assertEquals(2, w.lanes)
    }

    @Test fun `5줄 넘으면 +N`() {
        val ws = LocalDate.of(2026, 11, 29)
        val evs = (1..7).map { ev("e$it", "2026-12-01", "2026-12-01") }
        val w = layoutWeek(ws, evs)
        assertEquals(MAX_LANES, w.lanes)
        assertEquals(5, w.bars.size)
        assertEquals(2, w.hidden[2])
        assertEquals(0, w.hidden[1])
    }

    @Test fun `필터`() {
        val today = "2026-12-01"
        val rows = listOf(
            ev("드론쇼", "2026-11-30", "2026-12-02", "킨텍스", listOf("항공")),
            ev("식품전", "2026-12-10", "2026-12-12", "코엑스", listOf("식품")),
        )
        assertEquals(listOf("드론쇼"), rows.applyFilter(Filter(ongoingOnly = true), today).map { it.name })
        assertEquals(listOf("식품전"), rows.applyFilter(Filter(venues = setOf("코엑스")), today).map { it.name })
        assertEquals(listOf("드론쇼"), rows.applyFilter(Filter(query = "킨텍"), today).map { it.name })
        assertEquals(listOf("드론쇼"), rows.applyFilter(Filter(cats = setOf("항공")), today).map { it.name })
        assertEquals("11.30(월) ~ 12.2(수)", period("2026-11-30", "2026-12-02"))
    }

    @Test fun `버전 비교`() {
        assertTrue(UpdateChecker.isNewer("v1.2.10", "1.2.9"))
        assertTrue(UpdateChecker.isNewer("v0.2.0", "0.1.9-debug"))
        assertFalse(UpdateChecker.isNewer("v1.0.0", "1.0.0"))
        assertFalse(UpdateChecker.isNewer("v0.9.9", "1.0.0"))
    }
}
