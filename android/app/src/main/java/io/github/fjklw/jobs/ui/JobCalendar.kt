package io.github.fjklw.jobs.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.fjklw.expo.logic.monthWeeks
import io.github.fjklw.jobs.data.Job
import io.github.fjklw.jobs.logic.byDeadline
import io.github.fjklw.jobs.logic.latestFirst
import io.github.fjklw.jobs.logic.md
import io.github.fjklw.jobs.logic.shortCompany
import io.github.fjklw.jobs.ui.theme.X
import java.time.LocalDate
import java.time.YearMonth

/* 채용 캘린더: 공고를 마감일 칸에 넣는다. 칸이 좁아 회사 이름 3개까지만 보이고, 날짜를 누르면 아래에 그날 공고가 모두 나온다. */

private const val NAMES = 3
private const val ALWAYS = "상시"

private fun groupColor(j: Job) = when (j.groups.firstOrNull()) {
    "방산" -> Color(0xFFEF4444)
    "드론" -> Color(0xFF3B82F6)
    "항공우주" -> Color(0xFF8B5CF6)
    "공공·연구기관" -> Color(0xFF10B981)
    else -> Color(0xFF64748B)
}

fun LazyListScope.jobCalendar(
    rows: List<Job>, env: CardEnv, month: YearMonth, selected: LocalDate, open: SnapshotStateList<String>,
    onShift: (Int) -> Unit, onSelect: (LocalDate) -> Unit,
) {
    val byDay = rows.byDeadline(env.starred.keys)
    val minMonth = YearMonth.parse(env.today.take(7))
    val maxMonth = maxOf(minMonth, env.all.values.maxOfOrNull { it.end }?.takeIf { it.length == 10 }?.let { YearMonth.parse(it.take(7)) } ?: minMonth)
    item("calnav") {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { onShift(-1) }, enabled = month > minMonth) { Text("◀") }
            Text("${month.year}년 ${month.monthValue}월", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            TextButton(onClick = { onShift(1) }, enabled = month < maxMonth) { Text("▶") }
            TextButton(onClick = { onShift(0) }) { Text("오늘") }
            Text("마감 ${byDay.filterKeys { it.startsWith(month.toString()) }.values.sumOf { it.size }}건", color = X.c.muted, fontSize = 12.sp,
                textAlign = TextAlign.End, modifier = Modifier.weight(1f).padding(end = 8.dp))
        }
    }
    item("dow") {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            "일월화수목금토".forEachIndexed { i, w ->
                Text(w.toString(), Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 12.sp,
                    color = when (i) { 0 -> X.c.sun; 6 -> X.c.sat; else -> X.c.muted })
            }
        }
    }
    for (ws in monthWeeks(month)) {
        item("w|$ws") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(86.dp)) {
                for (i in 0..6) {
                    val d = ws.plusDays(i.toLong())
                    DayCell(d, i, byDay[d.toString()].orEmpty(), env, out = d.monthValue != month.monthValue, selected = d == selected,
                        modifier = Modifier.weight(1f).fillMaxHeight().clickable { onSelect(d) })
                }
            }
        }
    }
    val sel = byDay[selected.toString()].orEmpty()
    item("dayhead") { SectionHeader("${md(selected.toString())} 마감", "${sel.size}건", Modifier.padding(top = 6.dp)) }
    if (sel.isEmpty()) {
        item("dayempty") {
            Text("이 날 마감하는 공고가 없습니다.", color = X.c.muted, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
    } else cards(sel, env, "day")

    val always = rows.filter { it.end.isEmpty() }.latestFirst()
    if (always.isNotEmpty()) {
        val isOpen = ALWAYS in open
        item("always") {
            Row(Modifier.fillMaxWidth().clickable { if (isOpen) open.remove(ALWAYS) else open.add(ALWAYS) }.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Text(if (isOpen) "▾ " else "▸ ", color = X.c.muted)
                Text("상시·채용 시 마감", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("${always.size}건", color = X.c.muted, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp))
            }
        }
        if (isOpen) cards(always, env, ALWAYS)
    }
}

@Composable
private fun DayCell(d: LocalDate, dow: Int, jobs: List<Job>, env: CardEnv, out: Boolean, selected: Boolean, modifier: Modifier) {
    val isToday = d.toString() == env.today
    Column(
        modifier.border(0.5.dp, X.c.line)
            .background(if (selected) X.c.accentSoft else if (out) X.c.dim else Color.Transparent)
            .semantics { contentDescription = "${md(d.toString())} 마감 ${jobs.size}건" }
            .padding(1.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.padding(1.dp).size(20.dp).clip(CircleShape).background(if (isToday) MaterialTheme.colorScheme.primary else Color.Transparent),
                contentAlignment = Alignment.Center) {
                Text("${d.dayOfMonth}", fontSize = 12.sp, fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                    color = when {
                        isToday -> MaterialTheme.colorScheme.onPrimary
                        dow == 0 -> X.c.sun
                        dow == 6 -> X.c.sat
                        else -> MaterialTheme.colorScheme.onSurface
                    }.let { if (out && !isToday) it.copy(alpha = 0.45f) else it })
            }
            if (jobs.size > NAMES) Text("+${jobs.size - NAMES}", fontSize = 10.sp, color = X.c.muted, textAlign = TextAlign.End, maxLines = 1,
                modifier = Modifier.weight(1f).padding(end = 2.dp))
        }
        for (j in jobs.take(NAMES)) {
            Text((if (j.key in env.starred) "★" else "") + shortCompany(j.company), fontSize = 10.sp, lineHeight = 14.sp, maxLines = 1, softWrap = false,
                overflow = TextOverflow.Clip,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 1.dp, vertical = 1.dp).clip(RoundedCornerShape(3.dp))
                    .background(groupColor(j).copy(alpha = 0.22f)).padding(horizontal = 2.dp, vertical = 1.dp))
        }
    }
}
