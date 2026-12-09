package com.mr.alarmclock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.time.ZonedDateTime

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val id = i.getIntExtra(AlarmScheduler.EXTRA_ID, 0)
        val snooze = i.getBooleanExtra(AlarmScheduler.EXTRA_SNOOZE, false)
        val list = AlarmStore.load(c)
        val alarm = list.firstOrNull { it.id == id }

        if (id == AlarmScheduler.TIMER_ID) {
            TimerStore.finish(c)
        } else if (id == AlarmScheduler.TEST_ID) {
            // test alarm: nothing stored, just ring
        } else {
            if (alarm == null) return
            if (!snooze) {
                if (!alarm.enabled) return
                if (alarm.days == 0) {
                    // one-time alarm: switch it off after it rings
                    AlarmStore.save(c, list.map { if (it.id == id) it.copy(enabled = false) else it })
                } else {
                    // repeating alarm: arm the next occurrence (honours every-other-week)
                    AlarmScheduler.schedule(c, alarm, ZonedDateTime.now().plusSeconds(30))
                }
            }
        }
        NotificationManagerCompat.from(c).cancel(Notifs.upcomingId(id))

        val label = when (id) {
            AlarmScheduler.TIMER_ID -> "Timer"
            AlarmScheduler.TEST_ID -> "Test alarm"
            else -> alarm?.label?.ifBlank { null } ?: "Alarm"
        }
        ContextCompat.startForegroundService(
            c,
            Intent(c, AlarmService::class.java)
                .putExtra(AlarmScheduler.EXTRA_ID, id)
                .putExtra(AlarmScheduler.EXTRA_LABEL, label)
                .putExtra(AlarmScheduler.EXTRA_USED, i.getIntExtra(AlarmScheduler.EXTRA_USED, 0))
        )
    }
}

/** Shows / skips the "Upcoming alarm" notification. */
class UpcomingReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val id = i.getIntExtra(AlarmScheduler.EXTRA_ID, 0)
        if (i.action == AlarmScheduler.ACTION_SKIP) {
            AlarmScheduler.skipNext(c, id)
            return
        }
        val a = AlarmStore.load(c).firstOrNull { it.id == id } ?: return
        if (!a.enabled) return
        val next = a.nextTrigger() ?: return
        Notifs.showUpcoming(c, a, next)
    }
}

/** Pause / resume / cancel buttons on the running-timer notification. */
class TimerActionReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        when (i.action) {
            Notifs.ACT_TIMER_PAUSE -> TimerStore.pause(c)
            Notifs.ACT_TIMER_RESUME -> TimerStore.resume(c)
            Notifs.ACT_TIMER_CANCEL -> TimerStore.cancel(c)
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        AlarmScheduler.rescheduleAll(c)
    }
}
