package io.github.fjklw.jobs.logic

import io.github.fjklw.jobs.data.Job
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/* docs/app.js 의 날짜·필터 함수 이식. 날짜는 "yyyy-MM-dd" 문자열이라 문자열 비교 = 날짜 비교 */

private const val WEEK = "월화수목금토일"   // DayOfWeek.value 1(월)..7(일)

fun date(s: String): LocalDate = LocalDate.parse(s)

fun daysBetween(a: String, b: String): Int = ChronoUnit.DAYS.between(date(a), date(b)).toInt()

/** "12.3(수)" */
fun md(s: String): String {
    val d = date(s)
    return "${d.monthValue}.${d.dayOfMonth}(${WEEK[d.dayOfWeek.value - 1]})"
}

/** 마감까지 남은 날. 상시·미표시는 null */
fun Job.daysLeft(today: String): Int? = if (end.isEmpty()) null else daysBetween(today, end)

fun Job.isPast(today: String) = end.isNotEmpty() && end < today

/** 신입이 지원할 수 있는 공고 (신입·경력무관·인턴) */
fun Job.isJunior() = Regex("신입|무관|인턴").containsMatchIn(career)

data class Filter(
    val query: String = "",
    val groups: Set<String> = emptySet(),
    val roles: Set<String> = emptySet(),
    val newOnly: Boolean = false,
    val juniorOnly: Boolean = false,
) {
    val active get() = query.isNotBlank() || groups.isNotEmpty() || roles.isNotEmpty() || newOnly || juniorOnly
}

fun List<Job>.applyFilter(f: Filter): List<Job> {
    val q = f.query.trim().lowercase()
    return filter { j ->
        (f.groups.isEmpty() || j.groups.any { it in f.groups }) &&
            (f.roles.isEmpty() || j.roles.any { it in f.roles }) &&
            (!f.newOnly || j.isNew) &&
            (!f.juniorOnly || j.isJunior()) &&
            (q.isEmpty() || "${j.title} ${j.company} ${j.location} ${j.career} ${j.empType} ${j.groups.joinToString(" ")} ${j.roles.joinToString(" ")}"
                .lowercase().contains(q))
    }
}

/** 최신순: 오늘 신규 먼저, 그다음 등록일 최근 순 */
fun List<Job>.latestFirst(): List<Job> = sortedWith(compareByDescending<Job> { it.isNew }.thenByDescending { it.posted })

/** 마감순: 마감일 가까운 순, 상시는 맨 뒤 */
fun List<Job>.deadlineFirst(): List<Job> = sortedWith(compareBy<Job> { it.end.ifEmpty { "9999" } }.thenBy { it.company })
