package io.github.fjklw.expo.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.fjklw.jobs.BuildConfig
import io.github.fjklw.jobs.ui.theme.X
import io.github.fjklw.expo.work.DailyCheckWorker

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: AppViewModel, notifOk: Boolean, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val data by vm.data.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("박람회 설정", fontWeight = FontWeight.Bold) },
            navigationIcon = { TextButton(onClick = onBack) { Text("◀ 닫기") } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {

            Section("관심 분야", "새 박람회가 올라오면 알림이 옵니다 (하루 한 번 확인).")
            val cnt = data.live.flatMap { it.tags }.groupingBy { it }.eachCount()
            data.file?.cats.orEmpty().filter { it != "기타" }.forEach { c ->
                val on = c in prefs.cats
                Row(Modifier.fillMaxWidth().clickable { vm.setCats(if (on) prefs.cats - c else prefs.cats + c) },
                    verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = on, onCheckedChange = { vm.setCats(if (on) prefs.cats - c else prefs.cats + c) })
                    Text(c, modifier = Modifier.weight(1f))
                    Text("${cnt[c] ?: 0}", color = X.c.muted, fontSize = 13.sp)
                }
            }

            Section("알림", "☆ 표시한 박람회는 개막 7일 전에 알림이 옵니다.")
            Line("알림 권한", if (notifOk) "켜짐" else "꺼짐 — 알림이 오지 않습니다")
            Line("마지막 확인", prefs.lastCheck.ifEmpty { "아직 없음 (매일 아침 자동 확인)" })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                OutlinedButton(onClick = {
                    ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
                }) { Text("알림 설정 열기") }
                OutlinedButton(onClick = { DailyCheckWorker.runNow(ctx) }) { Text("지금 확인") }
            }
            if (BuildConfig.DEBUG) {
                OutlinedButton(onClick = { vm.debugForget(3); DailyCheckWorker.runNow(ctx) }, modifier = Modifier.padding(top = 4.dp)) {
                    Text("[디버그] 관심 분야 3건을 신규로 보고 확인")
                }
            }
            Note("알림이 늦거나 안 오면: 휴대폰 설정 → 애플리케이션 → 일정달력 → 배터리 → '제한 없음'으로 바꿔 주세요.")

            Section("일정 데이터", "전시장 공식 홈페이지 기준 · 오늘부터 12개월")
            Line("마지막 갱신", data.file?.updated ?: "-")
            data.file?.status?.forEach { (k, v) -> Line(k, v) }

            Note("이 앱은 ☆·관심 분야를 이 휴대폰에만 저장하며, 어떤 정보도 서버로 보내지 않습니다. 앱 버전과 업데이트는 채용 탭의 설정에 있습니다.")
        }
    }
}

@Composable
private fun Section(title: String, sub: String?) {
    HorizontalDivider(Modifier.padding(top = 20.dp), color = X.c.line)
    Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.padding(top = 14.dp))
    if (sub != null) Text(sub, fontSize = 13.sp, color = X.c.muted, modifier = Modifier.padding(top = 2.dp, bottom = 4.dp))
}

@Composable
private fun Line(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, color = X.c.muted, fontSize = 14.sp, modifier = Modifier.weight(0.4f))
        Text(value, fontSize = 14.sp, modifier = Modifier.weight(0.6f))
    }
}

@Composable
private fun Note(text: String) {
    Text(text, fontSize = 12.sp, color = X.c.muted, lineHeight = 18.sp, modifier = Modifier.padding(top = 10.dp))
}
