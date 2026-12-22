package io.github.fjklw.expo.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import android.provider.CalendarContract
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.fjklw.expo.data.Event
import io.github.fjklw.expo.logic.daysBetween
import io.github.fjklw.expo.logic.isOngoing
import io.github.fjklw.expo.logic.isPast
import io.github.fjklw.expo.logic.md
import io.github.fjklw.jobs.ui.theme.X
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * 박람회 카드 (docs/app.js card() 와 같은 구성)
 * @param gone ☆ 했던 것이 수집 목록에서 사라진 경우 ("일정 확인 필요")
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EventCard(
    e: Event,
    today: String,
    color: Color,
    starred: Boolean,
    gone: Boolean,
    onStar: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val past = e.isPast(today)
    val span = daysBetween(e.start, e.end) + 1
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
            .alpha(if (past || gone) 0.6f else 1f),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, X.c.line),
    ) {
        Row(Modifier.height(IntrinsicSize.Min).clickable(onClick = onOpen)) {   // 공식 페이지는 상세 화면에서
            Box(Modifier.width(4.dp).fillMaxHeight().background(color))
            Column(Modifier.width(76.dp).padding(start = 10.dp, top = 10.dp, bottom = 10.dp)) {
                Text(md(e.start), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(if (span > 1) "~ ${md(e.end)}" else "하루", fontSize = 12.sp, color = X.c.muted)
            }
            Column(Modifier.weight(1f).padding(vertical = 10.dp, horizontal = 6.dp)) {
                Text(
                    e.name,
                    fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    textDecoration = if (past) TextDecoration.LineThrough else null,
                )
                val tags = e.tags.filter { it != "기타" }
                if (tags.isNotEmpty()) {
                    FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        tags.forEach { Tag(it) }
                    }
                }
                val where = listOf(e.venue + if (e.region.isNotEmpty()) " (${e.region})" else "", e.hall, e.category)
                    .filter { it.isNotBlank() }.joinToString(" · ")
                Text(where, fontSize = 12.sp, color = X.c.muted, modifier = Modifier.padding(top = 4.dp))
                if (starred && !past) {
                    Text("📅 캘린더에 추가", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 6.dp).clip(RoundedCornerShape(4.dp))
                            .clickable { addToCalendar(ctx, e) }.padding(vertical = 2.dp))
                }
            }
            Column(Modifier.padding(top = 10.dp), horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (gone) Badge("일정 확인 필요", X.c.warn, X.c.onSoft)
                if (e.isNew) Badge("신규", X.c.new, X.c.newSoft)
                when {
                    e.isOngoing(today) -> Badge("진행중", X.c.on, X.c.onSoft)
                    past -> Badge("종료", X.c.muted, X.c.dim)
                    else -> Badge("D-${daysBetween(today, e.start)}", X.c.muted, X.c.dim)
                }
            }
            Box(
                Modifier.size(48.dp).clickable(onClick = onStar)
                    .semantics { contentDescription = if (starred) "관심 해제" else "관심 등록" },
                contentAlignment = Alignment.Center,
            ) {
                Text(if (starred) "★" else "☆", fontSize = 22.sp,
                    color = if (starred) Color(0xFFF59E0B) else X.c.muted)
            }
        }
    }
}

@Composable
fun Tag(text: String) {
    Text(text, fontSize = 11.sp, color = X.c.muted,
        modifier = Modifier.border(1.dp, X.c.line, RoundedCornerShape(50)).padding(horizontal = 7.dp, vertical = 1.dp))
}

@Composable
fun Badge(text: String, fg: Color, bg: Color) {
    Text(text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = fg,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 7.dp, vertical = 2.dp))
}

fun openUrl(ctx: Context, url: String) {
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    } catch (_: ActivityNotFoundException) { }
}

/** 폰의 캘린더 앱 '일정 추가' 화면 (종일 일정). 캘린더 앱이 없으면 구글 캘린더 웹 */
fun addToCalendar(ctx: Context, e: Event) {
    fun utcMillis(s: String, plus: Long = 0) =
        LocalDate.parse(s).plusDays(plus).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
    val location = listOf(e.venue, e.hall).filter { it.isNotBlank() }.joinToString(" ")
    val intent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.Events.TITLE, e.name)
        .putExtra(CalendarContract.Events.EVENT_LOCATION, location)
        .putExtra(CalendarContract.Events.DESCRIPTION, e.url)
        .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, utcMillis(e.start))
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, utcMillis(e.end, 1))
    try {
        ctx.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        val dates = "${e.start.replace("-", "")}/${LocalDate.parse(e.end).plusDays(1).toString().replace("-", "")}"
        openUrl(ctx, "https://calendar.google.com/calendar/render".toUri().buildUpon()
            .appendQueryParameter("action", "TEMPLATE").appendQueryParameter("text", e.name)
            .appendQueryParameter("dates", dates).appendQueryParameter("location", location)
            .appendQueryParameter("details", e.url).build().toString())
    }
}
