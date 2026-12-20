package io.github.fjklw.jobs.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.fjklw.jobs.data.GuideFile
import io.github.fjklw.jobs.ui.theme.X

/** 요령집 전체 보기: 공통 → 분야 → 직무 → 회사·기관 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuideScreen(guide: GuideFile?, groupOrder: List<String>, roleOrder: List<String>, onBack: () -> Unit) {
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("지원 요령집", fontWeight = FontWeight.Bold) },
            navigationIcon = { TextButton(onClick = onBack) { Text("◀ 닫기") } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
            if (guide == null) {
                Text("요령집을 아직 받지 못했습니다. 인터넷에 연결된 상태에서 목록을 당겨 새로고침하세요.",
                    color = X.c.muted, fontSize = 14.sp, modifier = Modifier.padding(top = 16.dp))
                return@Column
            }
            Text("경력 이직 기준으로 정리했습니다. 공고를 누르면 그 공고에 맞는 요령만 모아 보여 줍니다.",
                fontSize = 13.sp, color = X.c.muted, lineHeight = 19.sp, modifier = Modifier.padding(vertical = 6.dp))
            Head("공통")
            guide.common.forEach { s -> Fold(s.title) { MdText(s.text) } }
            Head("분야")
            ordered(guide.groups.keys, groupOrder).forEach { g -> Fold(g) { MdText(guide.groups.getValue(g)) } }
            Head("직무")
            ordered(guide.roles.keys, roleOrder).forEach { r -> Fold(r) { MdText(guide.roles.getValue(r)) } }
            if (guide.companies.isNotEmpty()) {
                Head("회사·기관 전형")
                guide.companies.sortedBy { it.name }.forEach { c ->
                    Fold(c.name, if (c.checked.isNotEmpty()) "확인 ${c.checked}" else "") { MdText(c.text) }
                }
            }
            Text("공개 자료를 바탕으로 정리한 참고용입니다. 실제 전형은 공고마다 다를 수 있습니다.",
                fontSize = 12.sp, color = X.c.muted, modifier = Modifier.padding(vertical = 16.dp))
        }
    }
}

@Composable
private fun Head(text: String) {
    Text(text, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(top = 14.dp, bottom = 2.dp))
}

/** 설정 파일의 순서를 따르고, 거기 없는 것은 뒤에 */
private fun ordered(keys: Set<String>, order: List<String>): List<String> =
    order.filter { it in keys } + keys.filter { it !in order }.sorted()
