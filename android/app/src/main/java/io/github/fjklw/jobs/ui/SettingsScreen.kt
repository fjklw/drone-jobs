package io.github.fjklw.jobs.ui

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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.fjklw.jobs.BuildConfig
import io.github.fjklw.jobs.data.UpdateChecker
import io.github.fjklw.jobs.ui.theme.X
import io.github.fjklw.jobs.work.DailyCheckWorker
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: AppViewModel, notifOk: Boolean, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val data by vm.data.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val update by vm.update.collectAsStateWithLifecycle()
    var updMsg by remember { mutableStateOf("") }
    val rule = prefs.alert
    val global = vm.market.global
    val tr by vm.translateStatus.collectAsStateWithLifecycle()
    var words by remember { mutableStateOf(rule.words) }
    var wordsLoaded by remember { mutableStateOf(rule.words.isNotEmpty()) }
    // 저장값이 늦게 도착하는 경우(화면을 막 연 직후) 한 번만 채움
    LaunchedEffect(rule.words) { if (!wordsLoaded && rule.words.isNotEmpty()) { words = rule.words; wordsLoaded = true } }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(if (global) "해외 채용 설정" else "채용 설정", fontWeight = FontWeight.Bold) },
            navigationIcon = { TextButton(onClick = onBack) { Text("◀ 닫기") } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {

            Section("새 공고 알림", "하루 한 번(오전 10시 무렵) 새로 올라온 공고를 묶어서 알려 줍니다.\n아래 조건을 하나도 고르지 않으면 새 공고 전부를 알립니다.")
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("새 공고 알림 받기", modifier = Modifier.weight(1f))
                Switch(checked = rule.enabled, onCheckedChange = { vm.setAlert(rule.copy(enabled = it)) })
            }

            if (rule.enabled) {
                Sub("분야 (하나만 맞아도 됨)")
                val gCnt = data.live.flatMap { it.groups }.groupingBy { it }.eachCount()
                data.file?.groups.orEmpty().forEach { g ->
                    CheckLine(g, g in rule.groups, gCnt[g] ?: 0) {
                        vm.setAlert(rule.copy(groups = if (g in rule.groups) rule.groups - g else rule.groups + g))
                    }
                }
                Sub("직무 (하나만 맞아도 됨)")
                val rCnt = data.live.flatMap { it.roles }.groupingBy { it }.eachCount()
                data.file?.roles.orEmpty().filter { it != "기타" }.forEach { r ->
                    CheckLine(r, r in rule.roles, rCnt[r] ?: 0) {
                        vm.setAlert(rule.copy(roles = if (r in rule.roles) rule.roles - r else rule.roles + r))
                    }
                }
                CheckLine(if (global) "신입·인턴 공고만" else "신입 지원 가능한 공고만", rule.juniorOnly, null) { vm.setAlert(rule.copy(juniorOnly = !rule.juniorOnly)) }
                if (global) {
                    CheckLine("국적·보안인가 요건 있는 공고는 빼기", rule.openOnly, data.live.count { it.restrict.isNotEmpty() }) {
                        vm.setAlert(rule.copy(openOnly = !rule.openOnly))
                    }
                }
                Sub("꼭 들어갈 말 (쉼표로 구분, 하나만 맞아도 됨)")
                OutlinedTextField(
                    // 입력할 때마다 저장 (뒤로 가기로 닫아도 남도록)
                    value = words, onValueChange = { words = it; wordsLoaded = true; vm.setAlert(rule.copy(words = it)) },
                    placeholder = { Text(if (global) "예: GNC, autonomy, 독일" else "예: 비행제어, 임베디드, 대전") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                val n = data.live.count { rule.copy(words = words).matches(it) }
                Note("지금 목록 기준으로 조건에 맞는 공고: ${n}건 / 전체 ${data.live.size}건")
            }

            Section("알림", "☆ 표시한 공고는 마감 3일 전에 알림이 옵니다.")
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
                    Text("[디버그] 조건에 맞는 3건을 신규로 보고 확인")
                }
            }
            Note("알림이 늦거나 안 오면: 휴대폰 설정 → 애플리케이션 → 일정달력 → 배터리 → '제한 없음'으로 바꿔 주세요.")

            if (global) {
                Section("자동 번역", "해외 공고 제목과 상세 화면의 본문을 한국어로 바꿔 보여 줍니다. 번역은 이 휴대폰 안에서 하며(Google ML Kit), 언어 모델만 처음 한 번 받습니다(언어마다 약 30MB).")
                CheckLine("제목·본문을 한국어로 번역", tr.enabled, null) { vm.setTranslate(!tr.enabled) }
                if (tr.enabled) {
                    val names = mapOf("en" to "영어", "zh" to "중국어", "de" to "독일어", "fr" to "프랑스어")
                    val got = tr.models.mapNotNull { names[it] }
                    Line("번역 모델", when {
                        tr.downloading && !tr.waitingWifi -> "받는 중…"
                        tr.ready -> "받음 (${got.joinToString("·")} → 한국어)"
                        tr.waitingWifi -> "Wi-Fi 연결을 기다리는 중"
                        else -> "아직 안 받음"
                    })
                    if (tr.ready && tr.total > 0) Line("제목 번역", if (tr.done < tr.total) "${tr.done} / ${tr.total}" else "완료 (${tr.total}건)")
                    if (!tr.ready && !(tr.downloading && !tr.waitingWifi)) {
                        OutlinedButton(onClick = { vm.downloadModels() }) { Text("지금 받기 (모바일 데이터도 사용)") }
                    }
                    tr.error?.let { Text(it, fontSize = 13.sp, color = X.c.warn) }
                    Note("기계 번역이라 직무 용어가 어색할 수 있어 원문 제목을 같이 보여 줍니다. 상세 화면의 '원문 보기'로 바꿔 볼 수 있습니다.")
                }
                Section("공고 데이터", "해외 드론·방산·항공우주 회사의 공식 채용 페이지(Greenhouse·Lever·Ashby·Personio·飞书招聘·北森)에서 매일 오전 9시 무렵 수집")
            } else {
                Section("공고 데이터", "사람인·잡코리아·잡알리오(공공기관)·회사 채용 사이트에서 매일 오전 9시 무렵 수집")
            }
            Line("마지막 갱신", data.file?.updated ?: "-")
            data.file?.status?.forEach { (k, v) -> Line(k, v) }
            Note(if (global) "국적·보안인가·비자 요건은 공고 본문 문구를 자동으로 찾은 것입니다. 지원 전에 반드시 원문을 확인하세요. 수집 대상 회사는 저장소의 해외설정.txt 에서 바꿀 수 있습니다."
                 else "지원 전에 반드시 원문 공고에서 마감일과 자격 요건을 확인하세요. 수집 대상 기업·검색어는 저장소의 검색설정.txt 에서 바꿀 수 있습니다.")

            Section("앱 정보", null)
            Line("버전", BuildConfig.VERSION_NAME)
            update?.let { u ->
                Line("새 버전", u.tag)
                OutlinedButton(onClick = { openUrl(ctx, u.apkUrl.ifEmpty { u.pageUrl }) }) { Text("새 버전 받기") }
            }
            TextButton(onClick = {
                updMsg = "확인 중…"
                scope.launch {
                    val u = vm.checkUpdate(force = true)
                    updMsg = when {
                        u == null -> "확인하지 못했습니다 (인터넷 연결 확인)"
                        u.tag.isEmpty() -> "아직 배포된 버전이 없습니다"
                        UpdateChecker.isNewer(u.tag, BuildConfig.VERSION_NAME) -> "새 버전 ${u.tag} 이 있습니다"
                        else -> "최신 버전입니다"
                    }
                }
            }) { Text("업데이트 확인") }
            if (updMsg.isNotEmpty()) Text(updMsg, fontSize = 13.sp, color = X.c.muted)
            Note(if (global) "이 앱은 ☆·알림 조건을 이 휴대폰에만 저장하며, 어떤 정보도 서버로 보내지 않습니다. 공고 본문은 상세 화면을 열 때 휴대폰이 그 회사 채용 페이지에서 직접 받고, 번역 모델은 Google 에서 받습니다."
                 else "이 앱은 ☆·알림 조건을 이 휴대폰에만 저장하며, 어떤 정보도 서버로 보내지 않습니다.")
        }
    }
}

@Composable
private fun CheckLine(label: String, on: Boolean, count: Int?, toggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = toggle), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = on, onCheckedChange = { toggle() })
        Text(label, modifier = Modifier.weight(1f))
        if (count != null) Text("$count", color = X.c.muted, fontSize = 13.sp)
    }
}

@Composable
private fun Section(title: String, sub: String?) {
    HorizontalDivider(Modifier.padding(top = 20.dp), color = X.c.line)
    Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.padding(top = 14.dp))
    if (sub != null) Text(sub, fontSize = 13.sp, color = X.c.muted, lineHeight = 19.sp, modifier = Modifier.padding(top = 2.dp, bottom = 4.dp))
}

@Composable
private fun Sub(text: String) {
    Text(text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp))
}

@Composable
private fun Line(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, color = X.c.muted, fontSize = 14.sp, modifier = Modifier.weight(0.35f))
        Text(value, fontSize = 14.sp, modifier = Modifier.weight(0.65f))
    }
}

@Composable
private fun Note(text: String) {
    Text(text, fontSize = 12.sp, color = X.c.muted, lineHeight = 18.sp, modifier = Modifier.padding(top = 10.dp))
}
