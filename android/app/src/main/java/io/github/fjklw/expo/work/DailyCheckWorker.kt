package io.github.fjklw.expo.work

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.fjklw.jobs.JobsApp
import io.github.fjklw.expo.logic.markSent
import io.github.fjklw.expo.logic.plan
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/** 하루 한 번: 일정 받기 → ☆ D-7 · 관심 분야 신규 판단 → 로컬 알림 */
class DailyCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val c = (applicationContext as JobsApp).expo
        val fresh = runCatching { c.events.refresh() }
        val data = fresh.getOrNull() ?: c.events.cached()
        if (data == null) return if (runAttemptCount < 3) Result.retry() else Result.failure()

        val today = LocalDate.now()
        val (user, state) = c.prefs.snapshot()
        val result = plan(data.events, user.starred, user.cats, state, today)
        var next = result.next
        var posted = 0
        for (n in result.notices) {
            if (Notifier.post(applicationContext, n)) {
                next = next.markSent(n, today)
                posted++
            }
        }
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("M.d HH:mm"))
        val note = when {
            fresh.isFailure -> "$stamp (네트워크 실패, 저장된 일정으로 확인)"
            posted > 0 -> "$stamp · 알림 ${posted}건"
            result.notices.isNotEmpty() -> "$stamp · 알림 권한이 없어 ${result.notices.size}건 못 보냄"
            else -> stamp
        }
        c.prefs.saveCheck(next, note)
        Log.i(TAG, "확인 완료: $note")
        return if (fresh.isFailure && runAttemptCount < 3) Result.retry() else Result.success()
    }

    companion object {
        private const val TAG = "ExpoCheck"
        private const val PERIODIC = "expo-daily-check"   // 채용 쪽 작업과 이름이 같으면 하나만 돈다
        private const val ONCE = "expo-check-now"

        /** 매일 09:30 무렵 (GitHub Actions 06:23 갱신 뒤). 정확한 시각은 안드로이드가 조정함 */
        fun schedule(context: Context) {
            val now = LocalDateTime.now()
            var first = now.toLocalDate().atTime(LocalTime.of(9, 30))
            if (!first.isAfter(now)) first = first.plusDays(1)
            val req = PeriodicWorkRequestBuilder<DailyCheckWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(Duration.between(now, first))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, req)
        }

        /** 설정 화면 '지금 확인' */
        fun runNow(context: Context) {
            val req = OneTimeWorkRequestBuilder<DailyCheckWorker>().build()
            WorkManager.getInstance(context).enqueueUniqueWork(ONCE, ExistingWorkPolicy.REPLACE, req)
        }
    }
}
