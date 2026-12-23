package io.github.fjklw.jobs.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.fjklw.jobs.MainActivity
import io.github.fjklw.jobs.R
import io.github.fjklw.jobs.logic.Notice
import io.github.fjklw.jobs.logic.NoticeKind

object Notifier {
    const val CH_DEADLINE = "starred_deadline"
    const val CH_NEW = "new_jobs"
    const val EXTRA_OPEN = "open"            // "star" | "new" | "global-star" | "global-new"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(listOf(
            NotificationChannel(CH_DEADLINE, "관심 공고 마감 임박", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "☆ 표시한 공고 마감 3일 전 알림" },
            NotificationChannel(CH_NEW, "새 채용 공고", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "알림 조건에 맞는 새 공고가 올라오면 하루 한 번 묶어서 알림" },
        ))
    }

    fun canPost(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    /** @return 실제로 띄웠으면 true */
    fun post(context: Context, n: Notice): Boolean {
        if (!canPost(context)) return false
        val deadline = n.kind == NoticeKind.DEADLINE
        val intent = Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_OPEN, (if (n.global) "global-" else "") + if (deadline) "star" else "new")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val id = if (deadline) (n.jobKey ?: n.title).hashCode() else if (n.global) 1_000_002 else 1_000_001
        val pi = PendingIntent.getActivity(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notif = NotificationCompat.Builder(context, if (deadline) CH_DEADLINE else CH_NEW)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setColor(0xFF1F4E78.toInt())
            .setContentTitle(n.title)
            .setContentText(n.lines.firstOrNull() ?: "")
            .setStyle(NotificationCompat.BigTextStyle().bigText(n.lines.joinToString("\n")))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        return try {
            NotificationManagerCompat.from(context).notify(id, notif)
            true
        } catch (_: SecurityException) {
            false
        }
    }
}
