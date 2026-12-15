package io.github.mohuddle.overhead.sky

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import io.github.mohuddle.overhead.MainActivity
import io.github.mohuddle.overhead.OverheadApp
import io.github.mohuddle.overhead.Palette
import io.github.mohuddle.overhead.R
import io.github.mohuddle.overhead.domain.shouldRunService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val BOOT_RESUME_NOTIFICATION_ID = 3

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        val app = context.applicationContext as OverheadApp
        app.appScope.launch {
            try {
                val config = app.store.config.first()
                if (!shouldRunService(config.watch, config.place)) return@launch
                if (canStartDataSyncFromBoot(Build.VERSION.SDK_INT)) {
                    try {
                        ContextCompat.startForegroundService(
                            app,
                            Intent(app, OverheadService::class.java),
                        )
                        return@launch
                    } catch (_: IllegalStateException) {
                        // ForegroundServiceStartNotAllowedException extends IllegalStateException.
                    }
                }
                app.store.setWatch(false)
                postBootResumeNotification(app)
            } catch (_: Exception) {
                // Never crash on boot broadcast handling.
            } finally {
                pending.finish()
            }
        }
    }

    private fun postBootResumeNotification(context: Context) {
        if (Build.VERSION.SDK_INT >= 33) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            "overhead-watch",
            "Watching",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            setSound(null, null)
            enableVibration(false)
        }
        manager.createNotificationChannel(channel)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val pending = PendingIntent.getActivity(
            context,
            BOOT_RESUME_NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, "overhead-watch")
            .setSmallIcon(R.drawable.ic_stat_plane)
            .setColor(Palette.Sky.toInt())
            .setContentTitle(BOOT_RESUME_TITLE)
            .setContentText(BOOT_RESUME_BODY)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setSilent(true)
            .build()
        manager.notify(BOOT_RESUME_NOTIFICATION_ID, notification)
    }
}
