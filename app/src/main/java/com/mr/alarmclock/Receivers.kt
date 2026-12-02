package com.mr.alarmclock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import java.time.ZonedDateTime

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val id = i.getIntExtra(AlarmScheduler.EXTRA_ID, 0)
        val snooze = i.getBooleanExtra(AlarmScheduler.EXTRA_SNOOZE, false)
        val list = AlarmStore.load(c)
        val alarm = list.firstOrNull { it.id == id }

        if (id != AlarmScheduler.TIMER_ID) {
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

        val label = if (id == AlarmScheduler.TIMER_ID) "Timer" else alarm?.label?.ifBlank { null } ?: "Alarm"
        ContextCompat.startForegroundService(
            c,
            Intent(c, AlarmService::class.java)
                .putExtra(AlarmScheduler.EXTRA_ID, id)
                .putExtra(AlarmScheduler.EXTRA_LABEL, label)
        )
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        AlarmScheduler.rescheduleAll(c)
    }
}
