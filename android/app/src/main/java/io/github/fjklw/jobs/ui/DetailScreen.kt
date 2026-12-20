package io.github.fjklw.jobs.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.fjklw.jobs.data.Advice
import io.github.fjklw.jobs.data.GuideFile
import io.github.fjklw.jobs.data.Job
import io.github.fjklw.jobs.logic.canAnalyze
import io.github.fjklw.jobs.logic.md
import io.github.fjklw.jobs.ui.theme.X

/** 공고 상세: 원문 열기 + AI 준비 포인트 + 회사·직무·분야·공통 요령 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    j: Job, today: String, starred: Boolean, advice: Advice?, guide: GuideFile?,
    onStar: () -> Unit, onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("지원 준비", fontWeight = FontWeight.Bold) },
            navigationIcon = { TextButton(onClick = onBack) { Text("◀ 닫기") } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
            // 공고 요약
            Text(j.company, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = X.c.muted)
            Text(j.title, fontSize = 18.sp, fontWeight = FontWeight.Bold, lineHeight = 24.sp, modifier = Modifier.padding(top = 2.dp))
            val meta = listOf(j.location, j.career, j.edu, j.empType, if (j.end.isNotEmpty()) "~${md(j.end)}" else j.endText, j.source)
                .filter { it.isNotBlank() }.joinToString(" · ")
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Text(meta, fontSize = 13.sp, color = X.c.muted, modifier = Modifier.weight(1f))
                DeadlineBadge(j, today)
            }
            FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                j.groups.forEach { Tag(it, true) }
                j.roles.filter { it != "기타" }.forEach { Tag(it) }
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { openUrl(ctx, j.url) }, enabled = j.url.isNotEmpty(), modifier = Modifier.weight(1f)) { Text("공고 원문 열기") }
                OutlinedButton(onClick = onStar) { Text(if (starred) "★ 관심" else "☆ 관심") }
            }
            if (j.alt.isNotEmpty()) {
                FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("같은 공고:", fontSize = 12.sp, color = X.c.muted)
                    j.alt.forEach { a ->
                        TextButton(onClick = { openUrl(ctx, a.url) }) { Text("${a.source} ↗", fontSize = 12.sp) }
                    }
                }
            }

            Text("이 공고 준비 포인트", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
            AdviceCard(j, advice)

            Text("지원 요령", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(top = 18.dp, bottom = 4.dp))
            if (guide == null) {
                Text("요령집을 아직 받지 못했습니다. 인터넷에 연결되면 받아 옵니다.", fontSize = 13.sp, color = X.c.muted)
            } else {
                guide.company(j.guide)?.let { c ->
                    Fold("${c.name} 전형·인재상", if (c.checked.isNotEmpty()) "확인 ${c.checked} · 공고마다 다를 수 있음" else "", startOpen = true) {
                        MdText(c.text)
                    }
                }
                j.roles.filter { it in guide.roles }.forEach { r -> Fold("직무 요령 · $r") { MdText(guide.roles.getValue(r)) } }
                j.groups.filter { it in guide.groups }.forEach { g -> Fold("분야 요령 · $g") { MdText(guide.groups.getValue(g)) } }
                guide.common.forEach { s -> Fold("공통 · ${s.title}") { MdText(s.text) } }
            }
            Text("요령은 공개 자료를 바탕으로 정리한 참고용입니다. 지원 조건과 일정은 반드시 공고 원문으로 확인하세요.",
                fontSize = 12.sp, color = X.c.muted, lineHeight = 18.sp, modifier = Modifier.padding(vertical = 16.dp))
        }
    }
}

@Composable
private fun AdviceCard(j: Job, a: Advice?) {
    when {
        a == null && !j.canAnalyze() -> Note("이 공고가 올라온 사이트는 본문 자동 수집을 허용하지 않아 AI 분석을 하지 않습니다. 원문의 자격요건을 보면서 아래 요령을 참고하세요.")
        a == null -> Note("아직 분석 전입니다. 매일 아침 수집할 때 새 공고부터 차례로 분석합니다.")
        a.note.isNotEmpty() -> Note(a.note)
        else -> Fold("AI 요약", "공고 본문 기준 · ${a.date}", startOpen = true) {
            if (a.summary.isNotEmpty()) Text(a.summary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 21.sp)
            ListBlock("필수 스펙", a.must)
            ListBlock("우대 사항", a.plus)
            ListBlock("강조할 경험", a.pitch)
            ListBlock("경력기술서·포트폴리오", a.portfolio)
            ListBlock("예상 면접 질문", a.interview)
            ListBlock("지원 전 확인", a.caution)
            Text("AI가 공고를 요약한 것이라 틀릴 수 있습니다.", fontSize = 11.sp, color = X.c.muted, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun ListBlock(title: String, items: List<String>) {
    if (items.isEmpty()) return
    Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
    items.forEach { BulletLine(it) }
}

@Composable
private fun Note(text: String) {
    Text(text, fontSize = 13.sp, color = X.c.muted, lineHeight = 20.sp, modifier = Modifier.padding(vertical = 4.dp))
}
