package io.github.fjklw.expo.logic

import io.github.fjklw.expo.data.Event
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/* docs/app.js renderCal() 의 주(週)별 막대 배치 이식. 주는 일요일 시작 */

const val MAX_LANES = 5

/** 한 주 안의 막대: c0..c1 = 요일 칸(0=일 ~ 6=토), lane = 몇 번째 줄 */
data class Bar(val event: Event, val c0: Int, val c1: Int, val lane: Int, val continuesLeft: Boolean, val continuesRight: Boolean)

data class WeekLayout(
    val start: LocalDate,          // 그 주 일요일
    val bars: List<Bar>,           // lane < MAX_LANES 인 것만
    val lanes: Int,                // 화면에 그릴 줄 수 (최대 MAX_LANES)
    val hidden: IntArray,          // 요일별 "+N개 더"
)

/** 달력에 보일 주들의 일요일 목록 (앞뒤 달 날짜 포함) */
fun monthWeeks(month: YearMonth): List<LocalDate> {
    val first = month.atDay(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
    val last = month.atEndOfMonth().with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY))
    return generateSequence(first) { it.plusWeeks(1) }.takeWhile { !it.isAfter(last) }.toList()
}

fun layoutWeek(weekStart: LocalDate, events: List<Event>, maxLanes: Int = MAX_LANES): WeekLayout {
    val ws = weekStart.toString()
    val we = weekStart.plusDays(6).toString()
    val inWeek = events.filter { it.start <= we && it.end >= ws }
        .sortedWith(compareBy<Event> { it.start }.thenByDescending { daysBetween(it.start, it.end) })

    val laneEnd = mutableListOf<Int>()
    val placed = mutableListOf<Bar>()
    for (e in inWeek) {
        val c0 = maxOf(0, ChronoUnit.DAYS.between(weekStart, date(e.start)).toInt())
        val c1 = minOf(6, ChronoUnit.DAYS.between(weekStart, date(e.end)).toInt())
        var lane = laneEnd.indexOfFirst { it < c0 }
        if (lane < 0) { lane = laneEnd.size; laneEnd.add(c1) } else laneEnd[lane] = c1
        placed += Bar(e, c0, c1, lane, continuesLeft = (e.start < ws), continuesRight = (e.end > we))
    }
    val hidden = IntArray(7) { day -> placed.count { it.lane >= maxLanes && it.c0 <= day && day <= it.c1 } }
    return WeekLayout(weekStart, placed.filter { it.lane < maxLanes }, minOf(laneEnd.size, maxLanes), hidden)
}
