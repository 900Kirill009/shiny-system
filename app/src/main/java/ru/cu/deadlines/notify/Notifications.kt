package ru.cu.deadlines.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import ru.cu.deadlines.R
import ru.cu.deadlines.model.Snapshot
import ru.cu.deadlines.storage.CacheStore
import ru.cu.deadlines.storage.SettingsStore
import ru.cu.deadlines.ui.MainActivity
import java.time.Instant

/** Только напоминания о дедлайнах: за сутки и за три часа. Без оценок. */
object Notifications {

    const val CHANNEL_ID = "deadline-reminders"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.notif_channel_desc)
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }

    fun fire(context: Context, snapshot: Snapshot) {
        val cache = CacheStore(context)
        val filters = SettingsStore(context).filters
        val due = ReminderLogic.due(snapshot.entries, Instant.now(), cache.notifiedKeys(), filters)
        if (due.isEmpty()) return

        ensureChannel(context)
        val allowed = canPostNotifications(context)

        due.forEach { reminder ->
            if (allowed) show(context, reminder)
        }
        cache.markNotified(due.map { it.key })
    }

    private fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun show(context: Context, reminder: Reminder) {
        val target = reminder.link?.let { intentForUrl(it) } ?: Intent(context, MainActivity::class.java)
        val open = PendingIntent.getActivity(
            context,
            reminder.key.hashCode(),
            target,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(reminder.title)
            .setContentText(reminder.text.lineSequence().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(reminder.text))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(reminder.key.hashCode(), notification)
        } catch (_: SecurityException) {
            // Пользователь выключил уведомления — молча пропускаем.
        }
    }

    private fun intentForUrl(url: String): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
