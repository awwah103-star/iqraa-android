package com.withkolan.iqraa

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.Calendar

/**
 * Tägliche Leseplan-Erinnerung.
 * Die Seite legt über IqraaNative.setReminder(...) Uhrzeit und Text fest und meldet über setReminderDone(datum),
 * wenn das Tagesziel erreicht ist — dann bleibt die Erinnerung an diesem Tag aus.
 * Nach Neustart des Handys oder App-Update wird der Wecker neu gestellt.
 */
class ReminderReceiver : BroadcastReceiver() {

    companion object {
        private const val PREFS = "iqraa_reminder"
        private const val ACTION_FIRE = "com.withkolan.iqraa.REMINDER"
        private const val CHANNEL_ID = "reminder"
        private const val NOTIF_ID = 8

        fun save(ctx: Context, on: Boolean, hour: Int, minute: Int, title: String, text: String) {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean("on", on)
                .putInt("hour", hour.coerceIn(0, 23))
                .putInt("minute", minute.coerceIn(0, 59))
                .putString("title", title.take(120))
                .putString("text", text.take(300))
                .apply()
            schedule(ctx)
        }

        fun setDone(ctx: Context, date: String) {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("done", date.take(10)).apply()
        }

        private fun pending(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
            ctx, 0,
            Intent(ctx, ReminderReceiver::class.java).setAction(ACTION_FIRE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        /** Stellt den Wecker auf den nächsten Termin (heute, falls die Zeit noch kommt, sonst morgen). */
        fun schedule(ctx: Context) {
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            am.cancel(pending(ctx))
            if (!p.getBoolean("on", false)) return
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, p.getInt("hour", 20))
                set(Calendar.MINUTE, p.getInt("minute", 0))
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= System.currentTimeMillis() + 5_000) add(Calendar.DAY_OF_YEAR, 1)
            }
            // Ungenauer Wecker: braucht keine Sonder-Erlaubnis, kann im Energiesparmodus einige Minuten später kommen
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pending(ctx))
        }

        private fun today(): String {
            val c = Calendar.getInstance()
            return String.format("%04d-%02d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
        }
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            ACTION_FIRE -> {
                val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                if (p.getBoolean("on", false) && p.getString("done", "") != today()) {
                    show(ctx, p.getString("title", null) ?: "Iqraa", p.getString("text", null) ?: "")
                }
                schedule(ctx)   // nächster Tag
            }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> schedule(ctx)
        }
    }

    private fun show(ctx: Context, title: String, text: String) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, UiText.get(ctx, "channel_reminder"), NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val open = PendingIntent.getActivity(
            ctx, 2,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val b = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(ctx, CHANNEL_ID)
        else @Suppress("DEPRECATION") Notification.Builder(ctx)
        val n = b.setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try { nm.notify(NOTIF_ID, n) } catch (e: SecurityException) { /* Benachrichtigungen nicht erlaubt */ }
    }
}
