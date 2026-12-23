package io.github.fjklw.jobs.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab as TabItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.fjklw.expo.ui.ExpoScreen
import io.github.fjklw.expo.ui.AppViewModel as ExpoViewModel

/** 위쪽 탭(박람회 | 채용 | 해외) + 고른 탭의 화면 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(jobs: AppViewModel, global: AppViewModel, expo: ExpoViewModel, requestNotifPermission: () -> Unit) {
    val ctx = LocalContext.current
    val saved by jobs.tab.collectAsStateWithLifecycle()
    val update by jobs.update.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        val tab = saved ?: return@Column
        PrimaryTabRow(selectedTabIndex = tab.ordinal, containerColor = MaterialTheme.colorScheme.background) {
            for (t in Tab.entries) {
                TabItem(selected = t == tab, onClick = { jobs.setTab(t) }, text = {
                    Text(t.label, fontSize = 16.sp, fontWeight = if (t == tab) FontWeight.Bold else FontWeight.Normal)
                })
            }
        }
        update?.let { u -> Banner("새 버전 ${u.tag} 이 있습니다.", "받기", { openUrl(ctx, u.apkUrl.ifEmpty { u.pageUrl }) }) }
        // 상태 표시줄 여백은 위에서 이미 썼으므로 안쪽 화면이 또 비우지 않게 한다
        Box(Modifier.weight(1f).consumeWindowInsets(WindowInsets.statusBars)) {
            when (tab) {
                Tab.EXPO -> ExpoScreen(expo, requestNotifPermission)
                Tab.JOBS -> JobsScreen(jobs, requestNotifPermission)
                Tab.GLOBAL -> JobsScreen(global, requestNotifPermission)
            }
        }
    }
}
