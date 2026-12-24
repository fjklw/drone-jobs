package io.github.fjklw.jobs.ui

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.fjklw.jobs.data.Job
import io.github.fjklw.jobs.logic.Filter
import io.github.fjklw.jobs.logic.applyFilter
import io.github.fjklw.jobs.logic.daysLeft
import io.github.fjklw.jobs.logic.isInterest
import io.github.fjklw.jobs.logic.isOpen
import io.github.fjklw.jobs.ui.theme.X
import io.github.fjklw.jobs.work.Notifier

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JobsScreen(vm: AppViewModel, requestNotifPermission: () -> Unit) {
    val ctx = LocalContext.current
    val data by vm.data.collectAsStateWithLifecycle()
    val ui by vm.ui.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var notifOk by remember { mutableStateOf(Notifier.canPost(ctx)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { notifOk = Notifier.canPost(ctx) }

    // 이 앱은 알림이 핵심이라, 공고를 처음 받으면 알림 권한을 한 번 물음
    LaunchedEffect(data.file != null, prefs.notifAsked) {
        if (data.file != null && !prefs.notifAsked && !Notifier.canPost(ctx)) {
            vm.setNotifAsked()
            requestNotifPermission()
        }
    }

    val guide by vm.guide.collectAsStateWithLifecycle()
    val advice by vm.advice.collectAsStateWithLifecycle()
    val ko by vm.titlesKo.collectAsStateWithLifecycle()

    if (ui.settings) {
        BackHandler { vm.showSettings(false) }
        SettingsScreen(vm, notifOk, onBack = { vm.showSettings(false) })
        return
    }
    val star = { j: Job -> if (j.key in prefs.starred) vm.removeStar(j.key) else vm.toggleStar(j); Unit }
    ui.detail?.let { key ->
        val j = data.all[key] ?: prefs.starred[key]?.toJob(key)
        if (j != null) {
            BackHandler { vm.openDetail(null) }
            DetailScreen(j, vm.today, key in prefs.starred, advice[key], guide, vm::posting, onStar = { star(j) }, onBack = { vm.openDetail(null) },
                global = vm.market.global,
                translation = if (vm.market.global) DetailTranslation(ko[j.title], vm::globalBody, vm::translate, vm.translateStatus, vm::downloadModels) else null)
            return
        }
    }
    if (ui.guide) {
        BackHandler { vm.showGuide(false) }
        GuideScreen(guide, data.file?.groups.orEmpty(), data.file?.roles.orEmpty(), onBack = { vm.showGuide(false) })
        return
    }

    val env = CardEnv(vm.today, prefs.starred, data.all, star, { j: Job -> vm.openDetail(j.key) }, ko)
    val rows = remember(data.live, ui.filter, prefs.starred.keys, ko) {
        data.live.applyFilter(ui.filter, prefs.starred.keys) { j -> ko[j.title].orEmpty() }
    }
    val openGroups = remember { mutableStateListOf<String>() }
    val listState = rememberLazyListState()
    LaunchedEffect(ui.view) { listState.scrollToItem(0) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(vm.market.title, fontWeight = FontWeight.Bold, fontSize = 19.sp)
                        data.file?.let {
                            val nw = data.live.count { j -> j.isNew }
                            val tail = if (vm.market.global) "회사 ${data.live.map { j -> j.company }.toSet().size}곳"
                                       else "7일 안 마감 ${data.live.count { j -> (j.daysLeft(vm.today) ?: 99) <= 7 }}"
                            Text("갱신 ${it.updated} · 신규 $nw · $tail",
                                fontSize = 12.sp, color = X.c.muted)
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { showFilters = !showFilters }) {
                        Text(if (ui.filter.active) "🔎•" else "🔎", fontSize = 18.sp)
                    }
                    IconButton(onClick = { vm.showGuide(true) }) { Text("📘", fontSize = 18.sp) }
                    IconButton(onClick = { vm.showSettings(true) }) { Text("⚙", fontSize = 20.sp) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            NavigationBar {
                for (v in vm.views) {
                    NavigationBarItem(
                        selected = ui.view == v,
                        onClick = { vm.setView(v) },
                        icon = { Text(v.icon, fontSize = 18.sp) },
                        label = { Text(v.label) },
                    )
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (ui.view != View.STAR) {
                if (vm.market.global) OpenRow(ui.filter, data, vm::setFilter) else InterestRow(ui.filter, data, vm::setFilter)
            }
            if (showFilters && ui.view != View.STAR) FilterPanel(ui.filter, data, vm::setFilter, vm.market.global)

            if (!notifOk) {
                Banner("알림이 꺼져 있어 새 공고·마감 알림이 오지 않습니다.", "켜기", {
                    ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
                }, warn = true)
            }
            data.error?.let { Banner(it, "다시 시도", vm::refresh, warn = true) }
            if (!showFilters && ui.filter.active && ui.view != View.STAR) {
                Banner("필터 적용 중 · ${rows.size}건", "해제", { vm.setFilter(ui.filter.cleared()) })
            }

            if (data.loading && data.file == null) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator()
                }
                return@Column
            }

            PullToRefreshBox(isRefreshing = data.refreshing, onRefresh = vm::refresh, modifier = Modifier.weight(1f)) {
                LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 16.dp)) {
                    when (ui.view) {
                        View.CAL -> jobCalendar(rows, env, ui.month, ui.selected, openGroups, vm::shiftMonth, vm::select)
                        View.LATEST -> latestView(rows, env)
                        View.DEADLINE -> deadlineView(rows, env)
                        View.GROUP -> {
                            val groups = data.file?.groups.orEmpty()
                                .let { all -> if (ui.filter.groups.isEmpty()) all else all.filter { it in ui.filter.groups } }
                            groupView(rows, groups, openGroups, env)
                        }
                        View.STAR -> starView(env)
                    }
                }
            }
        }
    }
}

/** 관심 기업 / 전체. 숨은 공고가 있다는 것을 늘 알 수 있게 두 건수를 함께 보인다 */
@Composable
private fun InterestRow(f: Filter, data: DataState, onChange: (Filter) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(f.interestOnly, { onChange(f.copy(interestOnly = true)) }, { Text("관심 기업 ${data.live.count { it.isInterest() }}") })
        FilterChip(!f.interestOnly, { onChange(f.copy(interestOnly = false)) }, { Text("전체 ${data.live.size}") })
    }
}

/** 해외: 국적·보안인가 요건 없는 공고 / 전체. 미국 방산 공고는 대부분 시민권·보안인가가 필요해 기본은 '요건 없음' */
@Composable
private fun OpenRow(f: Filter, data: DataState, onChange: (Filter) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(f.openOnly, { onChange(f.copy(openOnly = true)) }, { Text("국적 요건 없음 ${data.live.count { it.isOpen() }}") })
        FilterChip(!f.openOnly, { onChange(f.copy(openOnly = false)) }, { Text("전체 ${data.live.size}") })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterPanel(f: Filter, data: DataState, onChange: (Filter) -> Unit, global: Boolean = false) {
    Column(Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
        OutlinedTextField(
            value = f.query, onValueChange = { onChange(f.copy(query = it)) },
            placeholder = { Text(if (global) "회사·공고·나라 검색 (예: GNC, 독일)" else "회사·공고·지역 검색 (예: 제어, 대전)") }, singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(f.newOnly, { onChange(f.copy(newOnly = !f.newOnly)) }, { Text("신규만") })
            FilterChip(f.juniorOnly, { onChange(f.copy(juniorOnly = !f.juniorOnly)) }, { Text(if (global) "신입·인턴" else "신입 가능") })
            if (f.active) FilterChip(false, { onChange(f.cleared()) }, { Text("모두 해제") })
        }
        if (global) {
            // 나라: 요건 칩을 반영한 건수, 많은 순
            val base = if (f.openOnly) data.live.filter { it.isOpen() } else data.live
            val cnt = base.flatMap { it.countries }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                cnt.forEach { (c, n) ->
                    val on = c in f.countries
                    FilterChip(on, { onChange(f.copy(countries = if (on) f.countries - c else f.countries + c)) }, { Text("$c $n") })
                }
            }
        }
        val groupCnt = data.live.flatMap { it.groups }.groupingBy { it }.eachCount()
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            data.file?.groups.orEmpty().filter { (groupCnt[it] ?: 0) > 0 }.forEach { g ->
                val on = g in f.groups
                FilterChip(on, { onChange(f.copy(groups = if (on) f.groups - g else f.groups + g)) }, { Text("$g ${groupCnt[g]}") })
            }
        }
        val roleCnt = data.live.flatMap { it.roles }.groupingBy { it }.eachCount()
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            data.file?.roles.orEmpty().filter { (roleCnt[it] ?: 0) > 0 }.forEach { r ->
                val on = r in f.roles
                FilterChip(on, { onChange(f.copy(roles = if (on) f.roles - r else f.roles + r)) }, { Text("$r ${roleCnt[r]}") })
            }
        }
    }
}
