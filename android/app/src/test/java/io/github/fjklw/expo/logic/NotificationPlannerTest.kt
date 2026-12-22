package io.github.fjklw.expo.logic

import io.github.fjklw.expo.data.CheckState
import io.github.fjklw.expo.data.Event
import io.github.fjklw.expo.data.snapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class NotificationPlannerTest {
    private val today = LocalDate.of(2026, 12, 1)

    private fun ev(name: String, start: String, end: String = start, tags: List<String> = emptyList(), venue: String = "코엑스") =
        Event(key = "$name|$start|$venue", name = name, start = start, end = end, venue = venue, hall = "A홀", tags = tags)

    private val seeded = CheckState(seeded = true, seen = emptySet(), sent = emptyMap())

    @Test fun `D-7 범위 안에서만 알림`() {
        val d8 = ev("여덟", "2026-12-09")
        val d7 = ev("일곱", "2026-12-08")
        val d0 = ev("오늘", "2026-12-01")
        val past = ev("어제", "2026-11-30", "2026-12-02")
        val rows = listOf(d8, d7, d0, past)
        val starred = rows.associate { it.key to it.snapshot() }
        val r = plan(rows, starred, emptySet(), seeded.copy(seen = rows.map { it.key }.toSet()), today)
        val titles = r.notices.map { it.title }.sorted()
        assertEquals(listOf("[D-7] 일곱", "[오늘 개막] 오늘"), titles)
        assertEquals("12.8(화) · 코엑스 A홀", r.notices.first { it.title.contains("일곱") }.lines[0])
    }

    @Test fun `이미 보낸 D-7 은 다시 안 보냄`() {
        val e = ev("일곱", "2026-12-05")
        val state = seeded.copy(seen = setOf(e.key), sent = mapOf("${e.key}|d7" to "2026-11-30"))
        assertTrue(plan(listOf(e), mapOf(e.key to e.snapshot()), emptySet(), state, today).notices.isEmpty())
    }

    @Test fun `목록에서 사라진 ☆ 은 사본으로 알리고 안내 문구 추가`() {
        val e = ev("사라짐", "2026-12-03")
        val r = plan(emptyList(), mapOf(e.key to e.snapshot()), emptySet(), seeded, today)
        assertEquals(1, r.notices.size)
        assertTrue(r.notices[0].lines.last().contains("바뀌었을 수"))
    }

    @Test fun `설치 직후 첫 확인은 신규 알림 없이 본 목록만 채움`() {
        val rows = listOf(ev("가", "2027-01-10", tags = listOf("항공")))
        val r = plan(rows, emptyMap(), setOf("항공"), CheckState(false, emptySet(), emptyMap()), today)
        assertTrue(r.notices.isEmpty())
        assertTrue(r.next.seeded)
        assertEquals(setOf(rows[0].key), r.next.seen)
    }

    @Test fun `관심 분야 신규는 처음 보는 것만 묶어서 한 번`() {
        val old = ev("예전", "2027-01-10", tags = listOf("항공"))
        val fresh = ev("새것", "2027-02-10", tags = listOf("항공", "IT"))
        val other = ev("딴분야", "2027-02-11", tags = listOf("식품"))
        val r = plan(listOf(old, fresh, other), emptyMap(), setOf("항공"), seeded.copy(seen = setOf(old.key)), today)
        assertEquals(1, r.notices.size)
        val n = r.notices[0]
        assertEquals("관심 분야 새 박람회 1건", n.title)
        assertEquals(listOf("${fresh.key}|new"), n.ids)
        assertEquals("• 새것 (2.10(수), 코엑스) [항공]", n.lines[0])
        // 다음 실행에선 다시 안 나옴
        val again = plan(listOf(old, fresh, other), emptyMap(), setOf("항공"), r.next.markSent(n, today), today)
        assertTrue(again.notices.isEmpty())
    }

    @Test fun `15건 넘으면 외 N건`() {
        val rows = (1..20).map { ev("e$it", "2027-03-${"%02d".format(it)}", tags = listOf("항공")) }
        val n = plan(rows, emptyMap(), setOf("항공"), seeded, today).notices.single()
        assertEquals(16, n.lines.size)
        assertEquals("…외 5건", n.lines.last())
    }

    @Test fun `잠깐 목록에서 빠졌다 돌아와도 신규 아님, 오래된 기록은 정리`() {
        val e = ev("가", "2027-01-10", tags = listOf("항공"))
        val gone = plan(emptyList(), emptyMap(), setOf("항공"), seeded.copy(seen = setOf(e.key, "옛것|2026-08-01|코엑스")), today)
        assertTrue(e.key in gone.next.seen)
        assertTrue("옛것|2026-08-01|코엑스" !in gone.next.seen)
        assertTrue(plan(listOf(e), emptyMap(), setOf("항공"), gone.next, today).notices.isEmpty())
    }

    @Test fun `60일 넘게 이어지는 전시도 한 번 본 뒤엔 다시 신규가 아님`() {
        val long = ev("상설전", "2026-09-01", "2027-02-28", tags = listOf("항공"))   // 시작일이 KEEP_DAYS 보다 오래됨
        val first = plan(listOf(long), emptyMap(), setOf("항공"), seeded, today)
        assertEquals(1, first.notices.size)
        assertTrue(long.key in first.next.seen)
        val next = first.next.markSent(first.notices[0], today)
        val later = plan(listOf(long), emptyMap(), setOf("항공"),
            next.copy(sent = emptyMap()), today.plusDays(70))   // 보낸 기록이 정리된 뒤에도
        assertTrue(later.notices.isEmpty())
    }
}
