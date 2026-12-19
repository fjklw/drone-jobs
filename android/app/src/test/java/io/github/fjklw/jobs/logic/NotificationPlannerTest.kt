package io.github.fjklw.jobs.logic

import io.github.fjklw.jobs.data.CheckState
import io.github.fjklw.jobs.data.Job
import io.github.fjklw.jobs.data.Snapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class NotificationPlannerTest {
    private val today = LocalDate.of(2026, 12, 19)
    private fun job(key: String, end: String = "", groups: List<String> = listOf("드론"), roles: List<String> = listOf("SW·임베디드"),
                    title: String = "공고 $key", career: String = "경력") =
        Job(key = key, title = title, company = "회사$key", end = end, groups = groups, roles = roles, career = career)

    private val seeded = CheckState(seeded = true, seen = emptyMap(), sent = emptyMap())

    @Test fun `처음 실행(seeded=false)에는 신규 알림 없음`() {
        val r = plan(listOf(job("a")), emptyMap(), AlertRule(), CheckState(false, emptyMap(), emptyMap()), today)
        assertTrue(r.notices.isEmpty())
        assertTrue("a" in r.next.seen)
    }

    @Test fun `조건이 비어 있으면 새 공고 전부, 본 것은 제외`() {
        val st = seeded.copy(seen = mapOf("a" to "2026-12-18"))
        val r = plan(listOf(job("a"), job("b"), job("c")), emptyMap(), AlertRule(), st, today)
        assertEquals(1, r.notices.size)
        assertEquals(listOf("b|new", "c|new"), r.notices[0].ids)
        assertEquals("2026-12-18", r.next.seen["a"])     // 처음 본 날 유지
        assertEquals("2026-12-19", r.next.seen["b"])
    }

    @Test fun `분야·직무·말·신입 조건`() {
        val rows = listOf(
            job("drone-sw", groups = listOf("드론"), roles = listOf("SW·임베디드")),
            job("def-sw", groups = listOf("방산"), roles = listOf("SW·임베디드")),
            job("drone-hw", groups = listOf("드론"), roles = listOf("전자·통신"), title = "비행제어 보드", career = "신입·경력"),
        )
        fun keys(rule: AlertRule) = plan(rows, emptyMap(), rule, seeded, today).notices.flatMap { it.ids }.map { it.substringBefore("|") }
        assertEquals(listOf("drone-sw", "drone-hw"), keys(AlertRule(groups = setOf("드론"))))
        assertEquals(listOf("drone-sw"), keys(AlertRule(groups = setOf("드론"), roles = setOf("SW·임베디드"))))
        assertEquals(listOf("drone-hw"), keys(AlertRule(words = " 비행제어 , 없는말")))
        assertEquals(listOf("drone-hw"), keys(AlertRule(juniorOnly = true)))
        assertTrue(keys(AlertRule(enabled = false)).isEmpty())
    }

    @Test fun `마감 지난 새 공고는 알리지 않음`() {
        val r = plan(listOf(job("old", end = "2026-12-18")), emptyMap(), AlertRule(), seeded, today)
        assertTrue(r.notices.isEmpty())
    }

    @Test fun `관심 공고 마감 3일 전부터 한 번`() {
        val star = mapOf("s" to Snapshot("제목", "회사", end = "2026-12-22"))
        val rows = listOf(job("s", end = "2026-12-22"))
        val st = seeded.copy(seen = mapOf("s" to "2026-12-01"))
        val r = plan(rows, star, AlertRule(), st, today)
        assertEquals(1, r.notices.size)
        assertEquals("[마감 D-3] 회사s", r.notices[0].title)
        val after = r.next.markSent(r.notices[0], today)
        assertTrue(plan(rows, star, AlertRule(), after, today.plusDays(1)).notices.isEmpty())
        // 4일 전에는 아직
        assertTrue(plan(rows, star, AlertRule(), st, today.minusDays(1)).notices.isEmpty())
    }

    @Test fun `목록에서 사라진 관심 공고도 사본으로 알림`() {
        val star = mapOf("gone" to Snapshot("제목", "회사", end = "2026-12-19"))
        val r = plan(emptyList(), star, AlertRule(), seeded, today)
        assertEquals("[오늘 마감] 회사", r.notices.single().title)
        assertTrue(r.notices.single().lines.any { "사라졌" in it })
    }

    @Test fun `상시 공고는 마감 알림 없음, 필터 함수`() {
        val star = mapOf("p" to Snapshot("상시", "회사"))
        assertTrue(plan(emptyList(), star, AlertRule(), seeded, today).notices.isEmpty())
        val rows = listOf(job("x", career = "경력무관"), job("y", career = "경력 5년↑"))
        assertEquals(listOf("x"), rows.applyFilter(Filter(juniorOnly = true)).map { it.key })
        assertEquals(listOf("y", "x"), listOf(job("x", end = ""), job("y", end = "2026-12-20")).deadlineFirst().map { it.key })
        assertFalse(job("z", end = "2026-12-19").isPast("2026-12-19"))
    }

    @Test fun `오래되고 목록에 없는 기록은 정리, 목록에 있으면 유지`() {
        val st = seeded.copy(seen = mapOf("listed" to "2026-01-01", "gone" to "2026-01-01", "recent" to "2026-12-01"))
        val r = plan(listOf(job("listed")), emptyMap(), AlertRule(), st, today)
        assertEquals(setOf("listed", "recent"), r.next.seen.keys)
    }
}
