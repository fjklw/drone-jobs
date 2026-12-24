package io.github.fjklw.jobs.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.core.net.toUri
import io.github.fjklw.jobs.data.Job
import io.github.fjklw.jobs.logic.daysLeft
import io.github.fjklw.jobs.logic.isPast
import io.github.fjklw.jobs.logic.md
import io.github.fjklw.jobs.ui.theme.X

/**
 * 공고 카드 (docs/app.js card() 와 같은 구성). 누르면 지원 준비 화면(DetailScreen)이 열림
 * @param gone ☆ 했던 것이 수집 목록에서 사라진 경우
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JobCard(j: Job, today: String, starred: Boolean, gone: Boolean, onStar: () -> Unit, onOpen: () -> Unit,
            modifier: Modifier = Modifier, ko: String? = null) {
    val ctx = LocalContext.current
    val past = j.isPast(today)
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
            .alpha(if (past || gone) 0.6f else 1f),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, X.c.line),
    ) {
        Row(Modifier.clickable(onClick = onOpen)) {   // 누르면 지원 준비(상세) 화면, 원문은 그 안에서
            Column(Modifier.weight(1f).padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(j.company, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = X.c.muted,
                        modifier = Modifier.weight(1f, fill = false))
                    if (j.isNew) Badge("신규", X.c.new, X.c.newSoft, Modifier.padding(start = 6.dp))
                    if (gone) Badge("목록에서 사라짐", X.c.on, X.c.onSoft, Modifier.padding(start = 6.dp))
                }
                Text(
                    ko ?: j.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    textDecoration = if (past) TextDecoration.LineThrough else null,
                    modifier = Modifier.padding(top = 1.dp),
                )
                // 기계 번역이라 원문 제목을 작게 같이
                if (ko != null && ko != j.title) Text(j.title, fontSize = 12.sp, lineHeight = 16.sp, color = X.c.muted)
                val meta = listOf(shortLocation(j), j.career, j.edu, j.empType, if (j.end.isNotEmpty()) "~${md(j.end)}" else "",
                    j.source.takeIf { it != j.company }.orEmpty())
                    .filter { it.isNotBlank() }.distinct().joinToString(" · ")
                Text(meta, fontSize = 12.sp, color = X.c.muted, lineHeight = 17.sp, modifier = Modifier.padding(top = 3.dp))
                if (j.restrict.isNotEmpty() || j.visa.isNotEmpty()) {
                    FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (j.restrict.isNotEmpty()) Badge("⚠ ${j.restrict}", X.c.warn, X.c.onSoft)
                        visaLabel(j.visa)?.let { Tag(it) }
                    }
                }
                val tags = j.groups.map { it to true } + j.roles.filter { it != "기타" }.map { it to false }
                if (tags.isNotEmpty() || j.alt.isNotEmpty()) {
                    FlowRow(Modifier.padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        tags.forEach { (t, g) -> Tag(t, g) }
                        j.alt.forEach { a ->
                            Text("${a.source.substringBefore(',').take(20)} ↗", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clip(RoundedCornerShape(50)).clickable { openUrl(ctx, a.url) }
                                    .padding(horizontal = 4.dp, vertical = 1.dp))
                        }
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 4.dp, end = 2.dp)) {
                Box(
                    Modifier.size(44.dp).clickable(onClick = onStar)
                        .semantics { contentDescription = if (starred) "관심 해제" else "관심 등록" },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(if (starred) "★" else "☆", fontSize = 22.sp, color = if (starred) Color(0xFFF59E0B) else X.c.muted)
                }
                DeadlineBadge(j, today)
            }
        }
    }
}

/** 카드에 쓰는 근무지: 해외 공고는 '미국·호주 · Costa Mesa 외 2곳', 국내는 원문 그대로 */
fun shortLocation(j: Job): String {
    if (j.countries.isEmpty()) return j.location
    val places = j.location.split(';').map { it.trim() }.filter { it.isNotEmpty() }
    val first = places.firstOrNull()?.substringBefore(',')?.take(24).orEmpty()
    val more = if (places.size > 1) " 외 ${places.size - 1}곳" else ""
    return j.countries.joinToString("·") + if (first.isNotEmpty()) " · $first$more" else ""
}

fun visaLabel(v: String): String? = when (v) {
    "지원" -> "비자 후원 언급"
    "안 함" -> "비자 후원 안 함"
    else -> null
}

@Composable
fun DeadlineBadge(j: Job, today: String) {
    val n = j.daysLeft(today)
    when {
        n == null -> Badge(j.endText.ifEmpty { "상시" }.take(6), X.c.muted, X.c.dim)
        n < 0 -> Badge("마감", X.c.muted, X.c.dim)
        n == 0 -> Badge("오늘 마감", X.c.warn, X.c.onSoft)
        n <= 3 -> Badge("D-$n", X.c.warn, X.c.onSoft)
        n <= 7 -> Badge("D-$n", X.c.on, X.c.onSoft)
        else -> Badge("D-$n", X.c.muted, X.c.dim)
    }
}

@Composable
fun Tag(text: String, group: Boolean = false) {
    if (group) {
        Text(text, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(X.c.accentSoft).padding(horizontal = 7.dp, vertical = 1.dp))
    } else {
        Text(text, fontSize = 11.sp, color = X.c.muted,
            modifier = Modifier.border(1.dp, X.c.line, RoundedCornerShape(50)).padding(horizontal = 7.dp, vertical = 1.dp))
    }
}

@Composable
fun Badge(text: String, fg: Color, bg: Color, modifier: Modifier = Modifier) {
    Text(text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = fg,
        modifier = modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 7.dp, vertical = 2.dp))
}

fun openUrl(ctx: Context, url: String) {
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    } catch (_: ActivityNotFoundException) { }
}
