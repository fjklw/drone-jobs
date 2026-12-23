package io.github.fjklw.jobs

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import io.github.fjklw.expo.ui.AppViewModel as ExpoViewModel
import io.github.fjklw.jobs.ui.AppViewModel
import io.github.fjklw.jobs.ui.GlobalViewModel
import io.github.fjklw.jobs.ui.HomeScreen
import io.github.fjklw.jobs.ui.theme.JobsTheme
import io.github.fjklw.jobs.work.Notifier

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()
    private val globalVm: GlobalViewModel by viewModels()
    private val expoVm: ExpoViewModel by viewModels()

    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) openFrom(intent)
        setContent {
            JobsTheme {
                HomeScreen(vm, globalVm, expoVm, requestNotifPermission = {
                    if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFrom(intent)
    }

    /** 알림을 눌러 들어온 경우: 그 알림의 탭과 화면으로 */
    private fun openFrom(intent: Intent?) {
        val target = intent?.getStringExtra(Notifier.EXTRA_OPEN)
        vm.openFrom(target)
        globalVm.openFrom(target)
        expoVm.openFrom(target)
    }
}
