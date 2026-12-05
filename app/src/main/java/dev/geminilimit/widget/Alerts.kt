package dev.geminilimit.widget

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/**
 * Vibrates and shows a notification once when a window crosses the threshold (default 80%).
 * It re-arms after that window drops back below the threshold (i.e. after a reset).
 */
object Alerts {
    private const val CHANNEL = "limit_alerts"
    private val PATTERN = longArrayOf(0, 400, 200, 400, 200, 700)

    fun check(ctx: Context, p: Provider, u: Usage) {
        val limit = UsageStore.threshold(ctx)
        listOf("five" to u.fiveHour, "week" to u.weekly).forEach { (window, value) ->
            val alerted = UsageStore.wasAlerted(ctx, p, window)
            when {
                value >= limit && !alerted -> {
                    notify(ctx, p, window, value)
                    UsageStore.setAlerted(ctx, p, window, true)
                }
                value in 0 until limit && alerted -> UsageStore.setAlerted(ctx, p, window, false)
            }
        }
    }

    fun notify(ctx: Context, p: Provider, window: String, value: Int) {
        ensureChannel(ctx)
        vibrate(ctx)

        val windowName = ctx.getString(if (window == "five") R.string.label_five else R.string.label_week)
        val title = ctx.getString(R.string.alert_title, p.label, value)
        val text = ctx.getString(R.string.alert_text, windowName)
        val open = PendingIntent.getActivity(
            ctx, 2, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_refresh)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVibrate(PATTERN)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()

        val allowed = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (allowed) {
            NotificationManagerCompat.from(ctx).notify("${p.key}_$window".hashCode(), n)
        }
    }

    private fun ensureChannel(ctx: Context) {
        val mgr = ctx.getSystemService(NotificationManager::class.java)
        if (mgr.getNotificationChannel(CHANNEL) != null) return
        val ch = NotificationChannel(
            CHANNEL, ctx.getString(R.string.alert_channel), NotificationManager.IMPORTANCE_HIGH
        ).apply {
            enableVibration(true)
            vibrationPattern = PATTERN
        }
        mgr.createNotificationChannel(ch)
    }

    /** Vibrate directly too, so the alarm is felt even if the notification is silenced. */
    private fun vibrate(ctx: Context) {
        val vib: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
            ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        vib?.vibrate(VibrationEffect.createWaveform(PATTERN, -1))
    }
}
