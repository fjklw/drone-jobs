package io.github.fjklw.expo.logic

import io.github.fjklw.expo.data.CheckState
import io.github.fjklw.expo.data.Event
import io.github.fjklw.expo.data.Snapshot
import java.time.LocalDate

/* expo/notify.py build() 이식 — 서버(ntfy) 대신 폰이 직접 판단해 로컬 알림을 띄움.
 * 차이점: '신규'는 서버의 isNew(어제 대비)가 아니라 "이 폰이 처음 보는 key" 기준
 *        → 며칠 폰이 꺼져 있었어도 놓치지 않음. */

const val REMIND_DAYS = 7
const val MAX_LIST = 15
const val KEEP_DAYS = 60L

enum class NoticeKind { STARRED, NEW_IN_CATS }

data class Notice(
    val ids: List<String>,        // 보낸 기록 키 (중복 방지)
    val kind: NoticeKind,
    val title: String,
    val lines: List<String>,
    val eventKey: String? = null,
)

data class PlanResult(val notices: List<Notice>, val next: CheckState)

/**
 * @param rows   이번에 받은 전체 일정
 * @param state  지난번까지의 기록 (본 것·보낸 것)
 * @return 보낼 알림 + 저장할 새 기록 (알림을 실제로 보낸 뒤 next 를 저장)
 */
fun plan(
    rows: List<Event>,
    starred: Map<String, Snapshot>,
    cats: Set<String>,
    state: CheckState,
    today: LocalDate,
): PlanResult {
    val t = today.toString()
    val byKey = rows.associateBy { it.key }
    val out = mutableListOf<Notice>()

    // 1) ☆ D-7: 개막 0~7일 전 사이에 아직 안 보냈으면 한 번
    for ((key, snap) in starred) {
        val e = byKey[key] ?: snap.toEvent(key)
        val left = daysBetween(t, e.start)
        val id = "$key|d$REMIND_DAYS"
        if (left !in 0..REMIND_DAYS || id in state.sent) continue
        val whenStr = if (left == 0) "오늘 개막" else "D-$left"
        val where = listOf(e.venue, e.hall).filter { it.isNotBlank() }.joinToString(" ")
        val lines = mutableListOf("${period(e.start, e.end)} · $where")
        if (key !in byKey) lines += "(전시장 사이트에서 일정이 바뀌었을 수 있습니다)"
        out += Notice(listOf(id), NoticeKind.STARRED, "[$whenStr] ${e.name}", lines, key)
    }

    // 2) 관심 분야 신규: 이 폰이 처음 보는 것. 설치 직후 첫 목록(seeded=false)은 알리지 않음
    if (state.seeded && cats.isNotEmpty()) {
        val fresh = rows.filter { r ->
            r.key !in state.seen && r.end >= t && r.tags.any { it in cats } && "${r.key}|new" !in state.sent
        }
        if (fresh.isNotEmpty()) {
            val lines = fresh.take(MAX_LIST).map { r ->
                "• ${r.name} (${period(r.start, r.end)}, ${r.venue}) [${r.tags.filter { it in cats }.joinToString(", ")}]"
            }.toMutableList()
            if (fresh.size > MAX_LIST) lines += "…외 ${fresh.size - MAX_LIST}건"
            out += Notice(fresh.map { "${it.key}|new" }, NoticeKind.NEW_IN_CATS, "관심 분야 새 박람회 ${fresh.size}건", lines)
        }
    }

    // 다음 기록: 지금 받은 key 는 모두 '본 것'. 오래된 기록은 정리
    // (수집이 하루 실패해 목록에서 잠깐 빠졌다 돌아와도 다시 '신규'가 되지 않도록, 목록에 없다고 지우지 않고 날짜로만 정리)
    // 지금 목록에 있는 key 는 시작일이 오래됐어도 남김 — 60일 넘게 이어지는 전시를 날마다 '신규'로 다시 알리지 않도록
    val cutoff = today.minusDays(KEEP_DAYS).toString()
    val seen = state.seen.filterTo(HashSet()) { keyStart(it)?.let { s -> s >= cutoff } ?: true }
        .apply { rows.mapTo(this) { it.key } }
    val sent = state.sent.filterValues { it >= cutoff }
    return PlanResult(out, CheckState(seeded = true, seen = seen, sent = sent))
}

/** 보낸 알림을 기록에 반영 */
fun CheckState.markSent(n: Notice, today: LocalDate) = copy(sent = sent + n.ids.associateWith { today.toString() })

/** key = "정규화이름|yyyy-MM-dd|전시장" 의 시작일 */
private fun keyStart(key: String): String? = key.split("|").getOrNull(1)?.takeIf { it.length == 10 }
