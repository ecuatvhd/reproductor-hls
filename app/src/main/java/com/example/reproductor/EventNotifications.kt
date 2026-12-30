package com.example.reproductor

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

object EventTime {
    private val sourceZone = ZoneOffset.ofHours(1)

    fun instantForToday(time: String, date: LocalDate = LocalDate.now(sourceZone)): java.time.Instant? {
        val parsed = runCatching { LocalTime.parse(time.trim()) }.getOrNull() ?: return null
        return ZonedDateTime.of(date, parsed, sourceZone).toInstant()
    }

    fun localTime(time: String): String {
        val instant = instantForToday(time) ?: return time
        return DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())
            .withZone(ZoneId.systemDefault())
            .format(instant)
    }
}

object EventNotificationScheduler {
    private const val CHANNEL_ID = "ecu_events"
    private const val PREFS = "ecu_event_notifications"
    private const val KEY_SCHEDULES = "schedules"
    private const val EXTRA_TITLE = "event_title"
    private const val EXTRA_ID = "event_id"

    fun schedule(context: Context, events: List<Evento>) {
        createChannel(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val now = System.currentTimeMillis()
        val saved = JSONArray()

        events.forEach { event ->
            val start = EventTime.instantForToday(event.hora) ?: return@forEach
            val notifyAt = start.minus(Duration.ofMinutes(5))
            val millis = notifyAt.toEpochMilli()
            if (millis <= now) return@forEach

            val id = (event.titulo + "|" + event.hora).hashCode() and 0x7fffffff
            val intent = Intent(context, EventAlarmReceiver::class.java).apply {
                putExtra(EXTRA_TITLE, event.titulo)
                putExtra(EXTRA_ID, id)
            }
            val pending = PendingIntent.getBroadcast(
                context, id, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            setAlarm(alarmManager, millis, pending)

            saved.put(JSONObject().put("title", event.titulo).put("id", id).put("at", millis))
        }

        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_SCHEDULES, saved.toString()).apply()
    }

    fun restore(context: Context) {
        createChannel(context)
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_SCHEDULES, null) ?: return
        val saved = runCatching { JSONArray(raw) }.getOrNull() ?: return
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val now = System.currentTimeMillis()
        for (i in 0 until saved.length()) {
            val item = saved.optJSONObject(i) ?: continue
            val at = item.optLong("at")
            if (at <= now) continue
            val title = item.optString("title")
            val id = item.optInt("id")
            val intent = Intent(context, EventAlarmReceiver::class.java).apply {
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_ID, id)
            }
            val pending = PendingIntent.getBroadcast(
                context, id, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            setAlarm(alarmManager, at, pending)
        }
    }

    private fun setAlarm(alarmManager: AlarmManager, atMillis: Long, pending: PendingIntent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && alarmManager.canScheduleExactAlarms()) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending)
        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending)
        } else {
            // Respaldo si el usuario aún no concede el acceso a alarmas exactas.
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending)
        }
    }

    internal fun notify(context: Context, title: String, id: Int) {
        createChannel(context)
        val openApp = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_TITLE, title)
        }
        val content = PendingIntent.getActivity(
            context, id, openApp,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("ECUATVHD · Comienza en 5 minutos")
            .setContentText(title)
            .setStyle(NotificationCompat.BigTextStyle().bigText(title))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(content)
            .build()

        if (Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            NotificationManagerCompat.from(context).notify(id, notification)
        }
    }

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Avisos de partidos",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply { description = "Avisos cinco minutos antes de cada evento" }
            )
        }
    }
}

class EventAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        EventNotificationScheduler.notify(
            context,
            intent.getStringExtra("event_title") ?: "Evento ECUATVHD",
            intent.getIntExtra("event_id", 0)
        )
    }
}

class EventBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            EventNotificationScheduler.restore(context)
        }
    }
}
