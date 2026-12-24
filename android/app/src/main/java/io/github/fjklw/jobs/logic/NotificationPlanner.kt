package io.github.fjklw.jobs.logic

import io.github.fjklw.jobs.data.CheckState
import io.github.fjklw.jobs.data.Job
import io.github.fjklw.jobs.data.Snapshot
import java.time.LocalDate

/* jobs/notify.py build() 이식 — 서버(ntfy) 대신 폰이 직접 판단해 로컬 알림을 띄움.
 * 차이점: '신규'는 서버의 isNew(어제 대비)가 아니라 "이 폰이 처음 보는 key" 기준
 *        → 며칠 폰이 꺼져 있었어도 놓치지 않음. */

const val REMIND_DAYS = 3
const val MAX_LIST = 15
const val KEEP_DAYS = 120L

/** 새 공고 알림 조건 (설정 화면). 비어 있는 조건은 '전부' */
data class AlertRule(
    val enabled: Boolean = true,
    val groups: Set<String> = emptySet(),
    val roles: Set<String> = emptySet(),
    val words: String = "",          // 쉼표로 구분, 하나만 맞아도 됨 (제목·회사명)
    val juniorOnly: Boolean = false,
    val openOnly: Boolean = true,    // 해외: 국적·보안인가 요건 있는 공고는 알리지 않음 (국내 공고는 요건 값이 없어 영향 없음)
) {
    val wordList get() = words.split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() }
    val narrowed get() = groups.isNotEmpty() || roles.isNotEmpty() || wordList.isNotEmpty() || juniorOnly

    /** jobs/notify.py wanted() 와 같은 규칙 (+ 신입 가능만) */
    fun matches(j: Job, extra: String = ""): Boolean {
        if (groups.isNotEmpty() && j.groups.none { it in groups }) return false
        if (roles.isNotEmpty() && j.roles.none { it in roles }) return false
        if (juniorOnly && !j.isJunior()) return false
        if (openOnly && !j.isOpen()) return false
        val ws = wordList
        if (ws.isNotEmpty()) {
            val text = "${j.title} ${j.company} $extra".lowercase()
            if (ws.none { it in text }) return false
        }
        return true
    }
}

enum class NoticeKind { DEADLINE, NEW_JOBS }

data class Notice(
    val ids: List<String>,        // 보낸 기록 키 (중복 방지)
    val kind: NoticeKind,
    val title: String,
    val lines: List<String>,
    val jobKey: String? = null,
    val url: String? = null,
    val global: Boolean = false,  // 해외 탭 알림 (누르면 해외 탭으로)
)

data class PlanResult(val notices: List<Notice>, val next: CheckState)

/** 마감 표시: "~12/24" 또는 원문(상시채용 등) */
fun deadlineText(j: Job): String =
    if (j.end.isNotEmpty()) date(j.end).let { "~${it.monthValue}/${it.dayOfMonth}" } else j.endText.ifEmpty { "상시" }

/**
 * @param rows   이번에 받은 전체 공고
 * @param state  지난번까지의 기록 (본 것·보낸 것)
 * @param global 해외 공고 (알림 제목에 '해외'를 붙이고, 누르면 해외 탭으로)
 * @param ko     해외: 원문 제목 → 한국어 번역 (알림 글은 한국어로, 검색어는 원문·번역 둘 다에서 찾음)
 * @return 보낼 알림 + 저장할 새 기록 (알림을 실제로 보낸 뒤 next 를 저장)
 */
fun plan(
    rows: List<Job>,
    starred: Map<String, Snapshot>,
    rule: AlertRule,
    state: CheckState,
    today: LocalDate,
    global: Boolean = false,
    ko: Map<String, String> = emptyMap(),
): PlanResult {
    fun shown(j: Job) = ko[j.title] ?: j.title
    val t = today.toString()
    val byKey = rows.associateBy { it.key }
    val out = mutableListOf<Notice>()

    // 1) ☆ 마감 임박: 마감 0~3일 전 사이에 아직 안 보냈으면 한 번
    for ((key, snap) in starred) {
        val j = byKey[key] ?: snap.toJob(key)
        val left = j.daysLeft(t) ?: continue
        val id = "$key|d$REMIND_DAYS"
        if (left !in 0..REMIND_DAYS || id in state.sent) continue
        val whenStr = if (left == 0) "오늘 마감" else "마감 D-$left"
        val lines = mutableListOf(shown(j))
        if (key !in byKey) lines += "(목록에서 사라졌습니다 — 조기 마감됐을 수 있음)"
        out += Notice(listOf(id), NoticeKind.DEADLINE, "[$whenStr] ${j.company}", lines, key, j.url, global)
    }

    // 2) 새 공고: 이 폰이 처음 보는 것. 설치 직후 첫 목록(seeded=false)은 알리지 않음
    if (state.seeded && rule.enabled) {
        val fresh = rows.filter { j ->
            j.key !in state.seen && !j.isPast(t) && rule.matches(j, ko[j.title].orEmpty()) && "${j.key}|new" !in state.sent
        }.sortedBy { it.end.ifEmpty { "9999" } }
        if (fresh.isNotEmpty()) {
            val lines = fresh.take(MAX_LIST).map { j -> "• ${j.company} — ${shown(j)} (${deadlineText(j)})" }.toMutableList()
            if (fresh.size > MAX_LIST) lines += "…외 ${fresh.size - MAX_LIST}건"
            val title = if (global) "새 해외 채용 공고 ${fresh.size}건" else "새 채용 공고 ${fresh.size}건"
            out += Notice(fresh.map { "${it.key}|new" }, NoticeKind.NEW_JOBS, title, lines, global = global)
        }
    }

    // 다음 기록: 지금 받은 key 는 모두 '본 것'(처음 본 날 유지). 목록에서 빠진 것은 날짜가 지나면 정리
    val cutoff = today.minusDays(KEEP_DAYS).toString()
    val listed = rows.map { it.key }.toSet()
    val seen = (state.seen + rows.filter { it.key !in state.seen }.associate { it.key to t })
        .filter { (k, d) -> k in listed || d >= cutoff }
    val sent = state.sent.filterValues { it >= cutoff }
    return PlanResult(out, CheckState(seeded = true, seen = seen, sent = sent))
}

/** 보낸 알림을 기록에 반영 */
fun CheckState.markSent(n: Notice, today: LocalDate) = copy(sent = sent + n.ids.associateWith { today.toString() })
