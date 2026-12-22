package io.github.fjklw.expo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.fjklw.expo.data.Event
import io.github.fjklw.expo.logic.daysBetween
import io.github.fjklw.expo.logic.isOngoing
import io.github.fjklw.expo.logic.isPast
import io.github.fjklw.expo.logic.md
import io.github.fjklw.jobs.ui.theme.X

/** 박람회 상세: 기간·장소·분야 + 공식 페이지·캘린더 추가 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventDetailScreen(e: Event, today: String, starred: Boolean, gone: Boolean, onStar: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val past = e.isPast(today)
    val span = daysBetween(e.start, e.end) + 1
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("박람회 상세", fontWeight = FontWeight.Bold) },
            navigationIcon = { TextButton(onClick = onBack) { Text("◀ 닫기") } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Text(e.name, fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 27.sp)
            Row(Modifier.padding(top = 8.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                when {
                    past -> Badge("종료", X.c.muted, X.c.dim)
                    e.isOngoing(today) -> Badge("진행중", X.c.on, X.c.onSoft)
                    else -> Badge("D-${daysBetween(today, e.start)}", X.c.muted, X.c.dim)
                }
                if (e.isNew) Badge("신규", X.c.new, X.c.newSoft)
                if (gone) Badge("목록에서 사라짐 · 일정 확인 필요", X.c.warn, X.c.onSoft)
            }
            Fact("기간", if (span > 1) "${md(e.start)} ~ ${md(e.end)} (${span}일)" else "${md(e.start)} 하루")
            Fact("장소", e.venue + if (e.region.isNotEmpty()) " (${e.region})" else "")
            Fact("전시관", e.hall)
            Fact("분야", e.tags.joinToString(", "))
            Fact("분류", e.category)
            Button(onClick = { openUrl(ctx, e.url) }, enabled = e.url.isNotEmpty(), modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) {
                Text("공식 페이지 열기")
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { addToCalendar(ctx, e) }, enabled = !past, modifier = Modifier.weight(1f)) { Text("캘린더에 추가") }
                OutlinedButton(onClick = onStar) { Text(if (starred) "★ 관심" else "☆ 관심") }
            }
            Text("전시장 홈페이지에서 모은 일정입니다. 입장 시간과 사전 등록은 공식 페이지에서 확인하세요.",
                fontSize = 12.sp, color = X.c.muted, lineHeight = 18.sp, modifier = Modifier.padding(vertical = 14.dp))
        }
    }
}

@Composable
private fun Fact(label: String, value: String) {
    if (value.isBlank()) return
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, color = X.c.muted, fontSize = 14.sp, modifier = Modifier.width(64.dp))
        Text(value, fontSize = 14.sp, modifier = Modifier.weight(1f))
    }
}
