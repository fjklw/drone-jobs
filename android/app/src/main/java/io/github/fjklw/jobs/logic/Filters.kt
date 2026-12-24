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
    val interestOnly: Boolean = false,   // 관심 기업 공고만. 화면 위 칩으로 따로 고르므로 active 에는 넣지 않는다
    val openOnly: Boolean = false,       // 해외: 국적·보안인가 요건 없는 공고만. 화면 위 칩 (active 에 안 넣음)
    val countries: Set<String> = emptySet(),   // 해외: 근무 국가
) {
    val active get() = query.isNotBlank() || groups.isNotEmpty() || roles.isNotEmpty() || newOnly || juniorOnly || countries.isNotEmpty()

    /** '모두 해제' — 화면 위 칩(관심 기업만·요건 없는 것만)은 그대로 둠 */
    fun cleared() = Filter(interestOnly = interestOnly, openOnly = openOnly)
}

/** 해외: 국적·보안인가 요건이 본문에 없는 공고 */
fun Job.isOpen() = restrict.isEmpty()

/** 검색설정.txt 에 적어 둔 기업·기관의 공고 (검색어로만 걸린 공고는 아님) */
fun Job.isInterest() = matchedBy == "기업" || matchedBy == "기관"

/** @param starred ☆ 한 공고는 '관심 기업만'에서도 숨기지 않는다
 *  @param extra 검색에 같이 볼 글 (해외: 한국어로 번역한 제목) */
fun List<Job>.applyFilter(f: Filter, starred: Set<String> = emptySet(), extra: (Job) -> String = { "" }): List<Job> {
    val q = f.query.trim().lowercase()
    return filter { j ->
        (f.groups.isEmpty() || j.groups.any { it in f.groups }) &&
            (f.roles.isEmpty() || j.roles.any { it in f.roles }) &&
            (!f.newOnly || j.isNew) &&
            (!f.juniorOnly || j.isJunior()) &&
            (!f.interestOnly || j.isInterest() || j.key in starred) &&
            (!f.openOnly || j.isOpen() || j.key in starred) &&
            (f.countries.isEmpty() || j.countries.any { it in f.countries }) &&
            (q.isEmpty() || "${j.title} ${j.company} ${j.location} ${j.career} ${j.empType} ${j.groups.joinToString(" ")} ${j.roles.joinToString(" ")} ${j.countries.joinToString(" ")} ${extra(j)}"
                .lowercase().contains(q))
    }
}

/** 최신순: 오늘 신규 먼저, 그다음 등록일 최근 순 */
fun List<Job>.latestFirst(): List<Job> = sortedWith(compareByDescending<Job> { it.isNew }.thenByDescending { it.posted })

/** 마감순: 마감일 가까운 순, 상시는 맨 뒤 */
fun List<Job>.deadlineFirst(): List<Job> = sortedWith(compareBy<Job> { it.end.ifEmpty { "9999" } }.thenBy { it.company })

/** 달력용: 마감일 → 공고. 하루 안에서는 ☆ → 신규 → 회사 이름 순 */
fun List<Job>.byDeadline(starred: Set<String>): Map<String, List<Job>> = filter { it.end.isNotEmpty() }
    .sortedWith(compareByDescending<Job> { it.key in starred }.thenByDescending { it.isNew }.thenBy { shortCompany(it.company) })
    .groupBy { it.end }

/** 좁은 달력 칸에 쓰는 회사 이름 */
fun shortCompany(s: String): String = s.replace(Regex("""\(주\)|㈜|주식회사"""), "").trim()
