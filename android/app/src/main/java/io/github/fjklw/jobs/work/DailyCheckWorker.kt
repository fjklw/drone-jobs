package io.github.fjklw.jobs.work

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
import io.github.fjklw.jobs.data.Market
import io.github.fjklw.jobs.logic.markSent
import io.github.fjklw.jobs.logic.plan
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/** 하루 한 번: 공고 받기 → ☆ 마감 임박 · 새 공고 판단 → 로컬 알림. 국내·해외를 차례로 확인 */
class DailyCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        // 한쪽이 실패해도 다른 쪽 알림은 보낸다. 다시 시도해도 이미 보낸 알림은 기록돼 있어 중복되지 않음
        val got = Market.entries.map { check(it) }
        return when {
            got.all { it == Outcome.NO_DATA } -> if (runAttemptCount < 3) Result.retry() else Result.failure()
            Outcome.NETWORK in got || Outcome.NO_DATA in got -> if (runAttemptCount < 3) Result.retry() else Result.success()
            else -> Result.success()
        }
    }

    private enum class Outcome { OK, NETWORK, NO_DATA }

    private suspend fun check(m: Market): Outcome {
        val c = (applicationContext as JobsApp).container
        val repo = c.jobs(m)
        val store = c.prefs(m)
        val fresh = runCatching { repo.refresh() }
        val data = fresh.getOrNull() ?: repo.cached() ?: return Outcome.NO_DATA

        val today = LocalDate.now()
        val (user, state) = store.snapshot()
        val ko = if (m.global) c.translator.savedTitles() else emptyMap()
        val result = plan(data.jobs, user.starred, user.alert, state, today, global = m.global, ko = ko)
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
            fresh.isFailure -> "$stamp (네트워크 실패, 저장된 공고로 확인)"
            posted > 0 -> "$stamp · 알림 ${posted}건"
            result.notices.isNotEmpty() -> "$stamp · 알림 권한이 없어 ${result.notices.size}건 못 보냄"
            else -> "$stamp · 새 공고 없음"
        }
        store.saveCheck(next, note)
        Log.i(TAG, "${m.name} 확인 완료: $note")
        return if (fresh.isFailure) Outcome.NETWORK else Outcome.OK
    }

    companion object {
        private const val TAG = "JobsCheck"
        private const val PERIODIC = "daily-check"
        private const val ONCE = "check-now"

        /** 매일 10:00 무렵 (GitHub Actions 09:00 수집이 끝난 뒤). 정확한 시각은 안드로이드가 조정함 */
        fun schedule(context: Context) {
            val now = LocalDateTime.now()
            var first = now.toLocalDate().atTime(LocalTime.of(10, 0))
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
