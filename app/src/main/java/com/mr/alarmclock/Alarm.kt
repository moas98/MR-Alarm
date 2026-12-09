package com.mr.alarmclock

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * days: bit0 = Sunday ... bit6 = Saturday. 0 = one-time alarm.
 * altDays: subset of [days] that ring only every other week (double-tap a day in the editor).
 * anchorDay: epoch-day of the Sunday that starts an "on" week.
 * snoozeMin: 0 = snooze disabled.   snoozeCount: how many times the alarm may be snoozed (Samsung style).
 * skipUntil: occurrences up to this instant are skipped ("Dismiss" on the upcoming-alarm notification).
 */
data class Alarm(
    val id: Int,
    val hour: Int,
    val minute: Int,
    val label: String = "",
    val days: Int = 0,
    val altDays: Int = 0,
    val anchorDay: Long = 0L,
    val enabled: Boolean = true,
    val vibrate: Boolean = true,
    /** "" = device default alarm sound, otherwise a content:// or file:// URI */
    val soundUri: String = "",
    val soundName: String = "",
    val snoozeMin: Int = 10,
    val snoozeCount: Int = 3,
    val skipUntil: Long = 0L,
) {
    fun hasDay(i: Int) = (days and (1 shl i)) != 0

    /** True when at least one day alternates weeks. */
    val everyOtherWeek: Boolean get() = altDays != 0

    fun nextTrigger(from: ZonedDateTime = ZonedDateTime.now()): ZonedDateTime? {
        val base = if (skipUntil > from.toInstant().toEpochMilli())
            ZonedDateTime.ofInstant(Instant.ofEpochMilli(skipUntil), from.zone) else from
        val t = LocalTime.of(hour, minute)
        if (days == 0) {
            var dt = base.toLocalDate().atTime(t).atZone(base.zone)
            if (!dt.isAfter(base)) dt = base.toLocalDate().plusDays(1).atTime(t).atZone(base.zone)
            return dt
        }
        for (d in 0..30L) {
            val date = base.toLocalDate().plusDays(d)
            if (!hasDay(date.dayOfWeek.value % 7)) continue
            if ((altDays and (1 shl (date.dayOfWeek.value % 7))) != 0) {
                val weeks = (weekStart(date).toEpochDay() - anchorDay) / 7
                if (Math.floorMod(weeks, 2L) != 0L) continue
            }
            val dt = date.atTime(t).atZone(base.zone)
            if (dt.isAfter(base)) return dt
        }
        return null
    }
}

/** Sunday that starts the week containing [d]. */
fun weekStart(d: LocalDate): LocalDate = d.minusDays((d.dayOfWeek.value % 7).toLong())

object AlarmStore {
    private fun prefs(c: Context) = c.getSharedPreferences("mr_alarms", Context.MODE_PRIVATE)

    fun load(c: Context): List<Alarm> {
        val arr = JSONArray(prefs(c).getString("list", "[]") ?: "[]")
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Alarm(
                id = o.getInt("id"), hour = o.getInt("hour"), minute = o.getInt("minute"),
                label = o.optString("label"), days = o.optInt("days"),
                altDays = if (o.has("alt")) o.optInt("alt") else if (o.optBoolean("eow")) o.optInt("days") else 0,
                anchorDay = o.optLong("anchor"),
                enabled = o.optBoolean("on", true), vibrate = o.optBoolean("vib", true),
                soundUri = o.optString("sound"), soundName = o.optString("sname"),
                snoozeMin = o.optInt("snooze", 10), snoozeCount = o.optInt("snoozeN", 3), skipUntil = o.optLong("skip"),
            )
        }.sortedWith(compareBy<Alarm>({ it.hour }, { it.minute }))
    }

    fun save(c: Context, list: List<Alarm>) {
        val arr = JSONArray()
        list.forEach { a ->
            arr.put(
                JSONObject().put("id", a.id).put("hour", a.hour).put("minute", a.minute)
                    .put("label", a.label).put("days", a.days).put("alt", a.altDays)
                    .put("anchor", a.anchorDay).put("on", a.enabled).put("vib", a.vibrate)
                    .put("sound", a.soundUri).put("sname", a.soundName)
                    .put("snooze", a.snoozeMin).put("snoozeN", a.snoozeCount).put("skip", a.skipUntil)
            )
        }
        prefs(c).edit().putString("list", arr.toString()).apply()
    }
}

object AlarmScheduler {
    const val ACTION_TRIGGER = "com.mr.alarmclock.TRIGGER"
    const val ACTION_UPCOMING = "com.mr.alarmclock.UPCOMING"
    const val ACTION_SKIP = "com.mr.alarmclock.SKIP"
    const val EXTRA_ID = "alarm_id"
    const val EXTRA_LABEL = "alarm_label"
    const val EXTRA_SNOOZE = "alarm_snooze"
    const val EXTRA_USED = "snooze_used"
    const val EXTRA_SNOOZE_MIN = "alarm_snooze_min"
    const val TIMER_ID = -1
    const val TEST_ID = -2
    const val UPCOMING_MIN = 15
    private const val SNOOZE_BASE = 100_000
    private const val UPCOMING_BASE = 200_000
    const val SKIP_BASE = 500_000
    private const val TIMER_CODE = 999_999
    private const val TEST_CODE = 999_998
    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    private fun manager(c: Context) = c.getSystemService(AlarmManager::class.java)

    private fun pending(c: Context, code: Int, id: Int, label: String, snooze: Boolean, used: Int = 0): PendingIntent {
        val i = Intent(c, AlarmReceiver::class.java).setAction(ACTION_TRIGGER)
            .putExtra(EXTRA_ID, id).putExtra(EXTRA_LABEL, label).putExtra(EXTRA_SNOOZE, snooze).putExtra(EXTRA_USED, used)
        return PendingIntent.getBroadcast(c, code, i, FLAGS)
    }

    private fun upcomingPending(c: Context, id: Int): PendingIntent =
        PendingIntent.getBroadcast(
            c, UPCOMING_BASE + id,
            Intent(c, UpcomingReceiver::class.java).setAction(ACTION_UPCOMING).putExtra(EXTRA_ID, id), FLAGS
        )

    /** setAlarmClock() is exempt from Doze and fires at the exact time, even with the app closed. */
    private fun setAt(c: Context, millis: Long, op: PendingIntent) {
        val show = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        manager(c).setAlarmClock(AlarmManager.AlarmClockInfo(millis, show), op)
    }

    fun schedule(c: Context, a: Alarm, from: ZonedDateTime = ZonedDateTime.now()) {
        cancel(c, a.id)
        if (!a.enabled) return
        val next = a.nextTrigger(from) ?: return
        val at = next.toInstant().toEpochMilli()
        setAt(c, at, pending(c, a.id, a.id, a.label.ifBlank { "Alarm" }, false))
        // Samsung-style "Upcoming alarm" notification, shown 15 minutes before the alarm
        val showAt = maxOf(at - UPCOMING_MIN * 60_000L, System.currentTimeMillis() + 1_000L)
        runCatching { manager(c).setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, showAt, upcomingPending(c, a.id)) }
    }

    fun cancel(c: Context, id: Int) {
        manager(c).cancel(pending(c, id, id, "", false))
        manager(c).cancel(pending(c, SNOOZE_BASE + id, id, "", true))
        manager(c).cancel(upcomingPending(c, id))
        NotificationManagerCompat.from(c).cancel(Notifs.upcomingId(id))
    }

    /** "Dismiss" on the upcoming-alarm notification: skip only the next occurrence. */
    fun skipNext(c: Context, id: Int) {
        val list = AlarmStore.load(c)
        val a = list.firstOrNull { it.id == id } ?: return
        val next = a.nextTrigger() ?: return
        val updated = if (a.days == 0) a.copy(enabled = false)
        else a.copy(skipUntil = next.toInstant().toEpochMilli())
        AlarmStore.save(c, list.map { if (it.id == id) updated else it })
        schedule(c, updated)
    }

    fun scheduleSnooze(c: Context, id: Int, label: String, minutes: Int, used: Int) {
        setAt(c, System.currentTimeMillis() + minutes * 60_000L, pending(c, SNOOZE_BASE + id, id, label, true, used))
    }

    fun scheduleTimer(c: Context, atMillis: Long) =
        setAt(c, atMillis, pending(c, TIMER_CODE, TIMER_ID, "Timer", true))

    /** "Test alarm screen": rings in 10 seconds so you can lock the phone and check the lock-screen alarm. */
    fun scheduleTest(c: Context) =
        setAt(c, System.currentTimeMillis() + 10_000L, pending(c, TEST_CODE, TEST_ID, "Test alarm", true))

    fun cancelTimer(c: Context) = manager(c).cancel(pending(c, TIMER_CODE, TIMER_ID, "Timer", true))

    fun rescheduleAll(c: Context) {
        AlarmStore.load(c).forEach { schedule(c, it) }
        val t = TimerStore.read(c)
        if (t.end > System.currentTimeMillis()) { scheduleTimer(c, t.end); Notifs.showTimer(c, t.end, false, 0L) }
    }
}
