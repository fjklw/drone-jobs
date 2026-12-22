package io.github.fjklw.expo.logic

import io.github.fjklw.expo.data.Event
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/* docs/app.js 의 날짜·필터 함수 이식. 날짜는 "yyyy-MM-dd" 문자열이라 문자열 비교 = 날짜 비교 */

private const val WEEK = "월화수목금토일"   // DayOfWeek.value 1(월)..7(일)

fun date(s: String): LocalDate = LocalDate.parse(s)

fun daysBetween(a: String, b: String): Int = ChronoUnit.DAYS.between(date(a), date(b)).toInt()

fun weekday(d: LocalDate): Char = WEEK[d.dayOfWeek.value - 1]

/** "12.3(수)" */
fun md(s: String): String {
    val d = date(s)
    return "${d.monthValue}.${d.dayOfMonth}(${weekday(d)})"
}

/** "12.3(수)" 또는 "12.3(수) ~ 12.5(금)" */
fun period(start: String, end: String): String = if (start == end) md(start) else "${md(start)} ~ ${md(end)}"

fun Event.isOngoing(today: String) = start <= today && today <= end
fun Event.isPast(today: String) = end < today

data class Filter(
    val query: String = "",
    val venues: Set<String> = emptySet(),
    val cats: Set<String> = emptySet(),
    val ongoingOnly: Boolean = false,
    val newOnly: Boolean = false,
) {
    val active get() = query.isNotBlank() || venues.isNotEmpty() || cats.isNotEmpty() || ongoingOnly || newOnly
}

fun List<Event>.applyFilter(f: Filter, today: String): List<Event> {
    val q = f.query.trim().lowercase()
    return filter { e ->
        (f.venues.isEmpty() || e.venue in f.venues) &&
            (f.cats.isEmpty() || e.tags.any { it in f.cats }) &&
            (!f.ongoingOnly || e.isOngoing(today)) &&
            (!f.newOnly || e.isNew) &&
            (q.isEmpty() || "${e.name} ${e.venue} ${e.region} ${e.hall} ${e.category} ${e.tags.joinToString(" ")}"
                .lowercase().contains(q))
    }
}

/** 전시장별 색 (docs/app.js PALETTE 와 같은 순서) */
val PALETTE = longArrayOf(0xFF3B82F6, 0xFF10B981, 0xFFF59E0B, 0xFF8B5CF6, 0xFFEC4899, 0xFF06B6D4, 0xFFEF4444, 0xFF64748B)

fun venueColor(venues: List<String>, venue: String): Long {
    val i = venues.indexOf(venue)
    return PALETTE[(if (i < 0) 7 else i) % PALETTE.size]
}
