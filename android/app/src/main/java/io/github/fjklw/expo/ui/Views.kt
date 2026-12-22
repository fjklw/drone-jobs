package io.github.fjklw.expo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.fjklw.expo.data.Event
import io.github.fjklw.expo.data.Snapshot
import io.github.fjklw.expo.logic.MAX_LANES
import io.github.fjklw.expo.logic.WeekLayout
import io.github.fjklw.expo.logic.isOngoing
import io.github.fjklw.expo.logic.isPast
import io.github.fjklw.expo.logic.layoutWeek
import io.github.fjklw.expo.logic.monthWeeks
import io.github.fjklw.expo.logic.weekday
import io.github.fjklw.jobs.ui.theme.X
import java.time.LocalDate
import java.time.YearMonth

/** 카드 그리기에 필요한 공통 값 */
class CardEnv(
    val today: String,
    val venues: List<String>,
    val starred: Map<String, Snapshot>,
    val all: Map<String, Event>,
    val onStar: (Event) -> Unit,
    val onOpen: (Event) -> Unit,
)

private fun LazyListScope.cards(rows: List<Event>, env: CardEnv, keyPrefix: String) {
    items(rows, key = { "$keyPrefix|${it.key}" }) { e ->
        EventCard(
            e = e, today = env.today,
            color = Color(io.github.fjklw.expo.logic.venueColor(env.venues, e.venue)),
            starred = e.key in env.starred,
            gone = e.key !in env.all && !e.isPast(env.today),
            onStar = { env.onStar(e) },
            onOpen = { env.onOpen(e) },
        )
    }
}

fun LazyListScope.empty(text: String) {
    item("empty") {
        Text(text, color = X.c.muted, textAlign = TextAlign.Center, fontSize = 14.sp, lineHeight = 22.sp,
            modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 24.dp))
    }
}

@Composable
private fun SectionHeader(title: String, sub: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)
        .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.Bottom) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text(sub, color = X.c.muted, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp))
    }
}

/* ---------- 목록: 월별 ---------- */
fun LazyListScope.listView(rows: List<Event>, env: CardEnv) {
    if (rows.isEmpty()) return empty("조건에 맞는 일정이 없습니다.")
    rows.groupBy { it.start.take(7) }.forEach { (m, evs) ->
        stickyHeader("m|$m") { SectionHeader("${m.take(4)}년 ${m.substring(5).toInt()}월", "${evs.size}건") }
        cards(evs, env, m)
    }
}

/* ---------- 분야별: 접이식 ---------- */
fun LazyListScope.catView(rows: List<Event>, cats: List<String>, collapsed: SnapshotStateList<String>, env: CardEnv) {
    if (rows.isEmpty()) return empty("조건에 맞는 일정이 없습니다.")
    for (c in cats) {
        val evs = rows.filter { c in it.tags }
        if (evs.isEmpty()) continue
        val on = evs.count { it.isOngoing(env.today) }
        val open = c !in collapsed
        item("c|$c") {
            Row(Modifier.fillMaxWidth().clickable { if (open) collapsed.add(c) else collapsed.remove(c) }
                .padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (open) "▾" else "▸", color = X.c.muted, modifier = Modifier.width(18.dp))
                Text(c, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("${evs.size}건" + if (on > 0) " · 진행중 $on" else "", color = X.c.muted, fontSize = 13.sp,
                    modifier = Modifier.padding(start = 8.dp))
            }
        }
        if (open) cards(evs, env, c)
    }
}

/* ---------- ★ 관심 ---------- */
fun LazyListScope.starView(env: CardEnv) {
    val items = env.starred.map { (key, s) -> env.all[key] ?: s.toEvent(key) }
        .sortedWith(compareBy<Event> { it.isPast(env.today) }.thenBy { it.start })
    if (items.isEmpty()) return empty("아직 ☆ 표시한 박람회가 없습니다.\n목록에서 ☆을 누르면 여기에 모이고,\n개막 7일 전에 알림이 옵니다.")
    cards(items, env, "star")
}

/* ---------- 캘린더 ---------- */
private const val NUM_H = 26
private const val LANE_H = 21
private const val MORE_H = 18

fun LazyListScope.calendarView(
    rows: List<Event>, env: CardEnv, month: YearMonth, selected: LocalDate,
    minMonth: YearMonth, maxMonth: YearMonth,
    onShift: (Int) -> Unit, onSelect: (LocalDate) -> Unit,
) {
    val ms = month.toString()
    item("calnav") {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { onShift(-1) }, enabled = month > minMonth) { Text("◀") }
            Text("${month.year}년 ${month.monthValue}월", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            TextButton(onClick = { onShift(1) }, enabled = month < maxMonth) { Text("▶") }
            TextButton(onClick = { onShift(0) }) { Text("오늘") }
            Box(Modifier.weight(1f))
            Text("이번 달 시작 ${rows.count { it.start.startsWith(ms) }}건", color = X.c.muted, fontSize = 12.sp,
                modifier = Modifier.padding(end = 8.dp))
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
            WeekRow(layoutWeek(ws, rows), month, LocalDate.parse(env.today), selected, env, onSelect)
        }
    }
    val sel = selected.toString()
    val selRows = rows.filter { it.start <= sel && sel <= it.end }
    item("dayhead") {
        SectionHeader("${selected.monthValue}월 ${selected.dayOfMonth}일 (${weekday(selected)})", "${selRows.size}건",
            Modifier.padding(top = 8.dp))
    }
    if (selRows.isEmpty()) empty("이 날 열리는 박람회가 없습니다.") else cards(selRows, env, "day")
}

@Composable
private fun WeekRow(
    w: WeekLayout, month: YearMonth, today: LocalDate, selected: LocalDate,
    env: CardEnv, onSelect: (LocalDate) -> Unit,
) {
    val height = NUM_H + w.lanes * LANE_H + MORE_H
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(height.dp)) {
        val cw = maxWidth / 7
        // 날짜 칸
        Row(Modifier.fillMaxWidth().fillMaxHeight()) {
            for (i in 0..6) {
                val d = w.start.plusDays(i.toLong())
                val out = d.monthValue != month.monthValue
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .border(0.5.dp, X.c.line)
                        .background(when {
                            d == selected -> X.c.accentSoft
                            out -> X.c.dim
                            else -> Color.Transparent
                        })
                        .clickable { onSelect(d) },
                    contentAlignment = Alignment.TopStart,
                ) {
                    val isToday = d == today
                    Box(
                        Modifier.padding(3.dp).size(20.dp).clip(CircleShape)
                            .background(if (isToday) MaterialTheme.colorScheme.primary else Color.Transparent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("${d.dayOfMonth}", fontSize = 12.sp,
                            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                            color = when {
                                isToday -> MaterialTheme.colorScheme.onPrimary
                                i == 0 -> X.c.sun
                                i == 6 -> X.c.sat
                                else -> MaterialTheme.colorScheme.onSurface
                            }.let { if (out && !isToday) it.copy(alpha = 0.45f) else it })
                    }
                }
            }
        }
        // 막대
        for (b in w.bars) {
            val color = Color(io.github.fjklw.expo.logic.venueColor(env.venues, b.event.venue))
            val star = if (b.event.key in env.starred) "★ " else ""
            Row(
                Modifier.offset(x = cw * b.c0 + 1.dp, y = (NUM_H + b.lane * LANE_H).dp)
                    .width(cw * (b.c1 - b.c0 + 1) - 2.dp).height((LANE_H - 2).dp)
                    .clip(RoundedCornerShape(
                        topStart = if (b.continuesLeft) 0.dp else 4.dp, bottomStart = if (b.continuesLeft) 0.dp else 4.dp,
                        topEnd = if (b.continuesRight) 0.dp else 4.dp, bottomEnd = if (b.continuesRight) 0.dp else 4.dp))
                    .background(color.copy(alpha = 0.22f))
                    .clickable { env.onOpen(b.event) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!b.continuesLeft) Box(Modifier.width(3.dp).fillMaxHeight().background(color))
                Text(star + b.event.name, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Clip,
                    modifier = Modifier.padding(start = 3.dp).weight(1f, fill = false))
                if (b.event.isNew) Text("N", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = X.c.new,
                    modifier = Modifier.padding(horizontal = 3.dp))
            }
        }
        // +N개 더
        for (i in 0..6) {
            val n = w.hidden[i]
            if (n > 0) {
                Text("+${n}개", fontSize = 11.sp, color = X.c.muted, textAlign = TextAlign.Center,
                    modifier = Modifier.offset(x = cw * i, y = (NUM_H + MAX_LANES * LANE_H).dp).width(cw)
                        .clickable { onSelect(w.start.plusDays(i.toLong())) })
            }
        }
    }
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
