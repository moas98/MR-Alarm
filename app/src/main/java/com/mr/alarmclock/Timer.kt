package com.mr.alarmclock

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import kotlin.math.max

/** "mm:ss" or "h:mm:ss", rounding up like a real countdown. */
fun fmtDuration(ms: Long): String {
    val s = (ms + 999) / 1000
    fun p(v: Long) = v.toString().padStart(2, '0')
    return if (s >= 3600) "${s / 3600}:${p((s % 3600) / 60)}:${p(s % 60)}" else "${p(s / 60)}:${p(s % 60)}"
}

/** Persistent timer logic shared by the UI and the notification actions. */
object TimerStore {
    data class Snap(val total: Long, val end: Long, val left: Long)

    private fun p(c: Context) = c.getSharedPreferences("mr_timer", Context.MODE_PRIVATE)
    fun read(c: Context): Snap = p(c).let { Snap(it.getLong("total", 0L), it.getLong("end", 0L), it.getLong("left", 0L)) }
    private fun write(c: Context, s: Snap) =
        p(c).edit().putLong("total", s.total).putLong("end", s.end).putLong("left", s.left).apply()

    fun start(c: Context, ms: Long) {
        val end = System.currentTimeMillis() + ms
        write(c, Snap(ms, end, 0L))
        AlarmScheduler.scheduleTimer(c, end)
        Notifs.showTimer(c, end, false, 0L)
    }

    fun pause(c: Context) {
        val s = read(c)
        if (s.end <= 0L) return
        val left = max(s.end - System.currentTimeMillis(), 0L)
        write(c, Snap(s.total, 0L, left))
        AlarmScheduler.cancelTimer(c)
        Notifs.showTimer(c, 0L, true, left)
    }

    fun resume(c: Context) {
        val s = read(c)
        if (s.left <= 0L) return
        val end = System.currentTimeMillis() + s.left
        write(c, Snap(s.total, end, 0L))
        AlarmScheduler.scheduleTimer(c, end)
        Notifs.showTimer(c, end, false, 0L)
    }

    fun addMinute(c: Context) {
        val s = read(c)
        when {
            s.end > 0L -> {
                val end = s.end + 60_000L
                write(c, Snap(s.total + 60_000L, end, 0L))
                AlarmScheduler.scheduleTimer(c, end)
                Notifs.showTimer(c, end, false, 0L)
            }
            s.left > 0L -> {
                write(c, Snap(s.total + 60_000L, 0L, s.left + 60_000L))
                Notifs.showTimer(c, 0L, true, s.left + 60_000L)
            }
        }
    }

    fun cancel(c: Context) {
        write(c, Snap(0L, 0L, 0L))
        AlarmScheduler.cancelTimer(c)
        Notifs.cancelTimer(c)
    }

    /** The timer reached zero and the alarm service is ringing. */
    fun finish(c: Context) {
        write(c, Snap(0L, 0L, 0L))
        Notifs.cancelTimer(c)
    }
}

/** Compose-observable view of [TimerStore]. */
class TimerState(private val ctx: Context) {
    var totalMs by mutableLongStateOf(0L)
    var endAt by mutableLongStateOf(0L)
    var pausedLeft by mutableLongStateOf(0L)

    init { sync() }

    /** Re-read persisted state (also changed by the notification buttons). */
    fun sync() {
        val s = TimerStore.read(ctx)
        if (totalMs != s.total) totalMs = s.total
        if (endAt != s.end) endAt = s.end
        if (pausedLeft != s.left) pausedLeft = s.left
    }

    val running get() = endAt > 0L
    val paused get() = !running && pausedLeft > 0L
    val idle get() = !running && !paused

    fun leftMs(): Long = if (running) max(endAt - System.currentTimeMillis(), 0L) else pausedLeft

    fun start(ms: Long) { TimerStore.start(ctx, ms); sync() }
    fun pause() { TimerStore.pause(ctx); sync() }
    fun resume() { TimerStore.resume(ctx); sync() }
    fun addMinute() { TimerStore.addMinute(ctx); sync() }
    fun cancel() { TimerStore.cancel(ctx); sync() }
}
