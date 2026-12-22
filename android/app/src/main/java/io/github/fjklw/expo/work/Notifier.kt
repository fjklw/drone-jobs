package io.github.fjklw.expo.work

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
import io.github.fjklw.expo.logic.Notice
import io.github.fjklw.expo.logic.NoticeKind

object Notifier {
    const val CH_STARRED = "starred_d7"
    const val CH_NEW = "new_in_cats"
    const val EXTRA_OPEN = io.github.fjklw.jobs.work.Notifier.EXTRA_OPEN   // "expo-star" | "expo-new"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(listOf(
            NotificationChannel(CH_STARRED, "관심 박람회 D-7", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "☆ 표시한 박람회 개막 7일 전 알림" },
            NotificationChannel(CH_NEW, "관심 분야 새 박람회", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "관심 분야에 새 박람회가 올라오면 알림" },
        ))
    }

    fun canPost(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    /** @return 실제로 띄웠으면 true */
    fun post(context: Context, n: Notice): Boolean {
        if (!canPost(context)) return false
        val open = if (n.kind == NoticeKind.STARRED) "expo-star" else "expo-new"
        val intent = Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_OPEN, open)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val id = if (n.kind == NoticeKind.STARRED) (n.eventKey ?: n.title).hashCode() else 1_000_002
        val pi = PendingIntent.getActivity(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val text = n.lines.joinToString("\n")
        val notif = NotificationCompat.Builder(context, if (n.kind == NoticeKind.STARRED) CH_STARRED else CH_NEW)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setColor(0xFF1F4E78.toInt())
            .setContentTitle(n.title)
            .setContentText(n.lines.firstOrNull() ?: "")
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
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
