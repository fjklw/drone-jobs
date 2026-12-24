package io.github.fjklw.jobs.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.fjklw.jobs.data.Job
import io.github.fjklw.jobs.data.Snapshot
import io.github.fjklw.jobs.logic.daysLeft
import io.github.fjklw.jobs.logic.deadlineFirst
import io.github.fjklw.jobs.logic.latestFirst
import io.github.fjklw.jobs.ui.theme.X

/** 카드 그리기에 필요한 공통 값 */
class CardEnv(
    val today: String,
    val starred: Map<String, Snapshot>,
    val all: Map<String, Job>,
    val onStar: (Job) -> Unit,
    val onOpen: (Job) -> Unit = {},
    val ko: Map<String, String> = emptyMap(),    // 해외: 원문 제목 → 한국어
)

internal fun LazyListScope.cards(rows: List<Job>, env: CardEnv, keyPrefix: String) {
    items(rows, key = { "$keyPrefix|${it.key}" }) { j ->
        JobCard(j = j, today = env.today, starred = j.key in env.starred, gone = j.key !in env.all, onStar = { env.onStar(j) }, onOpen = { env.onOpen(j) },
            ko = env.ko[j.title])
    }
}

fun LazyListScope.empty(text: String) {
    item("empty") {
        Text(text, color = X.c.muted, textAlign = TextAlign.Center, fontSize = 14.sp, lineHeight = 22.sp,
            modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 24.dp))
    }
}

@Composable
internal fun SectionHeader(title: String, sub: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)
        .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.Bottom) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text(sub, color = X.c.muted, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp))
    }
}

/* ---------- 최신순 ---------- */
fun LazyListScope.latestView(rows: List<Job>, env: CardEnv) {
    if (rows.isEmpty()) return empty("조건에 맞는 공고가 없습니다.")
    val sorted = rows.latestFirst()
    val nw = sorted.count { it.isNew }
    if (nw > 0) {
        stickyHeader("h|new") { SectionHeader("오늘 새로 올라온 공고", "${nw}건") }
        cards(sorted.take(nw), env, "new")
        stickyHeader("h|rest") { SectionHeader("전체", "${sorted.size - nw}건") }
        cards(sorted.drop(nw), env, "rest")
    } else {
        cards(sorted, env, "all")
    }
}

/* ---------- 마감순 ---------- */
fun LazyListScope.deadlineView(rows: List<Job>, env: CardEnv) {
    if (rows.isEmpty()) return empty("조건에 맞는 공고가 없습니다.")
    val sorted = rows.deadlineFirst()
    val sections = listOf<Pair<String, (Int?) -> Boolean>>(
        "이번 주 마감" to { n -> n != null && n <= 7 },
        "2주 안에 마감" to { n -> n != null && n in 8..14 },
        "그 뒤 마감" to { n -> n != null && n > 14 },
        "상시·채용 시 마감" to { n -> n == null },
    )
    for ((title, f) in sections) {
        val part = sorted.filter { f(it.daysLeft(env.today)) }
        if (part.isEmpty()) continue
        stickyHeader("h|$title") { SectionHeader(title, "${part.size}건") }
        cards(part, env, title)
    }
}

/* ---------- 분야별: 접이식 ---------- */
fun LazyListScope.groupView(rows: List<Job>, groups: List<String>, open: SnapshotStateList<String>, env: CardEnv) {
    if (rows.isEmpty()) return empty("조건에 맞는 공고가 없습니다.")
    for (g in groups) {
        val js = rows.filter { g in it.groups }.latestFirst()
        if (js.isEmpty()) continue
        val nw = js.count { it.isNew }
        val isOpen = g in open
        item("g|$g") {
            Row(Modifier.fillMaxWidth().clickable { if (isOpen) open.remove(g) else open.add(g) }
                .padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (isOpen) "▾" else "▸", color = X.c.muted, modifier = Modifier.width(18.dp))
                Text(g, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("${js.size}건" + if (nw > 0) " · 신규 $nw" else "", color = X.c.muted, fontSize = 13.sp,
                    modifier = Modifier.padding(start = 8.dp))
            }
        }
        if (isOpen) cards(js, env, g)
    }
}

/* ---------- ★ 관심 ---------- */
fun LazyListScope.starView(env: CardEnv) {
    val items = env.starred.map { (key, s) -> env.all[key] ?: s.toJob(key) }.deadlineFirst()
    if (items.isEmpty()) return empty("아직 ☆ 표시한 공고가 없습니다.\n목록에서 ☆을 누르면 여기에 모이고,\n마감 3일 전에 알림이 옵니다.")
    cards(items, env, "star")
}

/** 화면 위 안내 띠 */
@Composable
fun Banner(text: String, action: String?, onAction: () -> Unit, warn: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(10.dp))
            .background(if (warn) X.c.onSoft else X.c.accentSoft).padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text, fontSize = 13.sp, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
        if (action != null) TextButton(onClick = onAction) { Text(action, fontWeight = FontWeight.SemiBold) }
    }
}
