package com.mr.alarmclock

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * days: bit0 = Sunday ... bit6 = Saturday. 0 = one-time alarm.
 * everyOtherWeek: chosen days ring on "on" weeks only (every 2nd week).
 * anchorDay: epoch-day of the Sunday that starts an "on" week.
 */
data class Alarm(
    val id: Int,
    val hour: Int,
    val minute: Int,
    val label: String = "",
    val days: Int = 0,
    val everyOtherWeek: Boolean = false,
    val anchorDay: Long = 0L,
    val enabled: Boolean = true,
    val vibrate: Boolean = true,
    /** "" = device default alarm sound, otherwise a content:// or file:// URI */
    val soundUri: String = "",
    val soundName: String = "",
) {
    fun hasDay(i: Int) = (days and (1 shl i)) != 0

    fun nextTrigger(from: ZonedDateTime = ZonedDateTime.now()): ZonedDateTime? {
        val t = LocalTime.of(hour, minute)
        if (days == 0) {
            var dt = from.toLocalDate().atTime(t).atZone(from.zone)
            if (!dt.isAfter(from)) dt = from.toLocalDate().plusDays(1).atTime(t).atZone(from.zone)
            return dt
        }
        for (d in 0..30L) {
            val date = from.toLocalDate().plusDays(d)
            if (!hasDay(date.dayOfWeek.value % 7)) continue
            if (everyOtherWeek) {
                val weeks = (weekStart(date).toEpochDay() - anchorDay) / 7
                if (Math.floorMod(weeks, 2L) != 0L) continue
            }
            val dt = date.atTime(t).atZone(from.zone)
            if (dt.isAfter(from)) return dt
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
                o.getInt("id"), o.getInt("hour"), o.getInt("minute"), o.optString("label"),
                o.optInt("days"), o.optBoolean("eow"), o.optLong("anchor"),
                o.optBoolean("on", true), o.optBoolean("vib", true),
                o.optString("sound"), o.optString("sname"),
            )
        }.sortedWith(compareBy<Alarm>({ it.hour }, { it.minute }))
    }

    fun save(c: Context, list: List<Alarm>) {
        val arr = JSONArray()
        list.forEach { a ->
            arr.put(
                JSONObject().put("id", a.id).put("hour", a.hour).put("minute", a.minute)
                    .put("label", a.label).put("days", a.days).put("eow", a.everyOtherWeek)
                    .put("anchor", a.anchorDay).put("on", a.enabled).put("vib", a.vibrate).put("sound", a.soundUri).put("sname", a.soundName)
            )
        }
        prefs(c).edit().putString("list", arr.toString()).apply()
    }
}

object AlarmScheduler {
    const val ACTION_TRIGGER = "com.mr.alarmclock.TRIGGER"
    const val EXTRA_ID = "alarm_id"
    const val EXTRA_LABEL = "alarm_label"
    const val EXTRA_SNOOZE = "alarm_snooze"
    const val TIMER_ID = -1
    private const val SNOOZE_BASE = 100_000
    private const val TIMER_CODE = 999_999

    private fun manager(c: Context) = c.getSystemService(AlarmManager::class.java)

    private fun pending(c: Context, code: Int, id: Int, label: String, snooze: Boolean): PendingIntent {
        val i = Intent(c, AlarmReceiver::class.java).setAction(ACTION_TRIGGER)
            .putExtra(EXTRA_ID, id).putExtra(EXTRA_LABEL, label).putExtra(EXTRA_SNOOZE, snooze)
        return PendingIntent.getBroadcast(c, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** setAlarmClock() is exempt from Doze and fires at the exact time, even with the app closed. */
    private fun setAt(c: Context, millis: Long, op: PendingIntent) {
        val show = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        manager(c).setAlarmClock(AlarmManager.AlarmClockInfo(millis, show), op)
    }

    fun schedule(c: Context, a: Alarm, from: ZonedDateTime = ZonedDateTime.now()) {
        cancel(c, a.id)
        if (!a.enabled) return
        val next = a.nextTrigger(from) ?: return
        setAt(c, next.toInstant().toEpochMilli(), pending(c, a.id, a.id, a.label.ifBlank { "Alarm" }, false))
    }

    fun cancel(c: Context, id: Int) {
        manager(c).cancel(pending(c, id, id, "", false))
        manager(c).cancel(pending(c, SNOOZE_BASE + id, id, "", true))
    }

    fun scheduleSnooze(c: Context, id: Int, label: String, minutes: Int) {
        setAt(c, System.currentTimeMillis() + minutes * 60_000L, pending(c, SNOOZE_BASE + id, id, label, true))
    }

    fun scheduleTimer(c: Context, atMillis: Long) =
        setAt(c, atMillis, pending(c, TIMER_CODE, TIMER_ID, "Timer", true))

    fun cancelTimer(c: Context) = manager(c).cancel(pending(c, TIMER_CODE, TIMER_ID, "Timer", true))

    fun rescheduleAll(c: Context) {
        AlarmStore.load(c).forEach { schedule(c, it) }
        val end = c.getSharedPreferences("mr_timer", Context.MODE_PRIVATE).getLong("end", 0L)
        if (end > System.currentTimeMillis()) scheduleTimer(c, end)
    }
}
