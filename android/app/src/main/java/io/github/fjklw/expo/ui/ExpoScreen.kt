package io.github.fjklw.expo.ui

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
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
import io.github.fjklw.expo.data.Event
import io.github.fjklw.expo.logic.Filter
import io.github.fjklw.expo.logic.applyFilter
import io.github.fjklw.expo.logic.isOngoing
import io.github.fjklw.expo.logic.isPast
import io.github.fjklw.jobs.ui.theme.X
import io.github.fjklw.expo.work.Notifier
import java.time.YearMonth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpoScreen(vm: AppViewModel, requestNotifPermission: () -> Unit) {
    val ctx = LocalContext.current
    val data by vm.data.collectAsStateWithLifecycle()
    val ui by vm.ui.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var notifOk by remember { mutableStateOf(Notifier.canPost(ctx)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { notifOk = Notifier.canPost(ctx) }

    // 처음 ☆ 하거나 관심 분야를 고를 때 알림 권한을 한 번 물음
    val wantsNotif = prefs.starred.isNotEmpty() || prefs.cats.isNotEmpty()
    LaunchedEffect(wantsNotif, prefs.notifAsked) {
        if (wantsNotif && !prefs.notifAsked && !Notifier.canPost(ctx)) {
            vm.setNotifAsked()
            requestNotifPermission()
        }
    }

    if (ui.settings) {
        BackHandler { vm.showSettings(false) }
        SettingsScreen(vm, notifOk, onBack = { vm.showSettings(false) })
        return
    }

    val star = { e: Event -> if (e.key in prefs.starred) vm.removeStar(e.key) else vm.toggleStar(e); Unit }
    ui.detail?.let { key ->
        val e = data.all[key] ?: prefs.starred[key]?.toEvent(key)
        if (e != null) {
            BackHandler { vm.openDetail(null) }
            EventDetailScreen(e, vm.today, starred = key in prefs.starred, gone = key !in data.all && !e.isPast(vm.today),
                onStar = { star(e) }, onBack = { vm.openDetail(null) })
            return
        }
    }

    val env = CardEnv(vm.today, data.venues, prefs.starred, data.all, star) { e: Event -> vm.openDetail(e.key) }
    val rows = remember(data.live, ui.filter) { data.live.applyFilter(ui.filter, vm.today) }
    val minMonth = YearMonth.now()
    val maxMonth = remember(data.live) {
        data.live.maxOfOrNull { YearMonth.parse(it.start.take(7)) }?.coerceAtLeast(minMonth) ?: minMonth
    }
    val collapsed = remember { mutableStateListOf<String>() }
    val listState = rememberLazyListState()
    LaunchedEffect(ui.view) { listState.scrollToItem(0) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("국내 박람회 일정", fontWeight = FontWeight.Bold, fontSize = 19.sp)
                        data.file?.let {
                            Text("갱신 ${it.updated} · 진행중 ${data.live.count { e -> e.isOngoing(vm.today) }} · 전체 ${data.live.size}",
                                fontSize = 12.sp, color = X.c.muted)
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { showFilters = !showFilters }) {
                        Text(if (ui.filter.active) "🔎•" else "🔎", fontSize = 18.sp)
                    }
                    IconButton(onClick = { vm.showSettings(true) }) { Text("⚙", fontSize = 20.sp) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            NavigationBar {
                for (v in View.entries) {
                    NavigationBarItem(
                        selected = ui.view == v,
                        onClick = { vm.setView(v) },
                        icon = { Text(when (v) { View.CAL -> "📅"; View.LIST -> "☰"; View.CAT -> "🏷"; View.STAR -> "★" }, fontSize = 18.sp) },
                        label = { Text(v.label.removePrefix("★ ")) },
                    )
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (showFilters && ui.view != View.STAR) FilterPanel(ui.filter, data, vm::setFilter)

            if (wantsNotif && !notifOk) {
                Banner("알림이 꺼져 있어 ☆·관심 분야 알림이 오지 않습니다.", "켜기", {
                    ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
                }, warn = true)
            }
            data.error?.let { Banner(it, "다시 시도", vm::refresh, warn = true) }

            if (data.loading && data.file == null) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator()
                }
                return@Column
            }

            PullToRefreshBox(isRefreshing = data.refreshing, onRefresh = vm::refresh, modifier = Modifier.weight(1f)) {
                LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 16.dp)) {
                    when (ui.view) {
                        View.CAL -> calendarView(rows, env, ui.month, ui.selected, minMonth, maxMonth, vm::shiftMonth, vm::select)
                        View.LIST -> listView(rows, env)
                        View.CAT -> {
                            val cats = data.file?.cats.orEmpty().let { all -> if (ui.filter.cats.isEmpty()) all else all.filter { it in ui.filter.cats } }
                            catView(rows, cats, collapsed, env)
                        }
                        View.STAR -> starView(env)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterPanel(f: Filter, data: DataState, onChange: (Filter) -> Unit) {
    Column(Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
        OutlinedTextField(
            value = f.query, onValueChange = { onChange(f.copy(query = it)) },
            placeholder = { Text("박람회명·전시장·분야 검색") }, singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(f.ongoingOnly, { onChange(f.copy(ongoingOnly = !f.ongoingOnly)) }, { Text("진행중만") })
            FilterChip(f.newOnly, { onChange(f.copy(newOnly = !f.newOnly)) }, { Text("신규만") })
            if (f.active) FilterChip(false, { onChange(Filter()) }, { Text("모두 해제") })
        }
        val venueCnt = data.live.groupingBy { it.venue }.eachCount()
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            venueCnt.entries.sortedByDescending { it.value }.forEach { (v, n) ->
                val on = v in f.venues
                FilterChip(on, { onChange(f.copy(venues = if (on) f.venues - v else f.venues + v)) }, { Text("$v $n") })
            }
        }
        val catCnt = data.live.flatMap { it.tags }.groupingBy { it }.eachCount()
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            data.file?.cats.orEmpty().filter { (catCnt[it] ?: 0) > 0 }.forEach { c ->
                val on = c in f.cats
                FilterChip(on, { onChange(f.copy(cats = if (on) f.cats - c else f.cats + c)) }, { Text("$c ${catCnt[c]}") })
            }
        }
    }
}
