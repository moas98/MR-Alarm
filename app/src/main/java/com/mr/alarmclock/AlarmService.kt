package com.mr.alarmclock

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class AlarmService : Service() {
    companion object {
        const val ACTION_DISMISS = "com.mr.alarmclock.DISMISS"
        const val ACTION_SNOOZE = "com.mr.alarmclock.SNOOZE"
        const val CHANNEL = "mr_alarm_ring"
        const val SNOOZE_MIN = 10
        val active = MutableStateFlow(false)
    }

    private var player: MediaPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val handler = Handler(Looper.getMainLooper())
    private val timeout = Runnable { stopRinging() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) { stopSelf(); return START_NOT_STICKY }
        val id = intent.getIntExtra(AlarmScheduler.EXTRA_ID, 0)
        val label = intent.getStringExtra(AlarmScheduler.EXTRA_LABEL) ?: "Alarm"
        when (intent.action) {
            ACTION_DISMISS -> stopRinging()
            ACTION_SNOOZE -> {
                AlarmScheduler.scheduleSnooze(this, id, label, SNOOZE_MIN)
                stopRinging()
            }
            else -> startRinging(id, label)
        }
        return START_NOT_STICKY
    }

    private fun startRinging(id: Int, label: String) {
        releaseMedia()
        active.value = true
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Alarms", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            }
        )
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val ring = PendingIntent.getActivity(
            this, 0,
            Intent(this, RingActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(AlarmScheduler.EXTRA_ID, id).putExtra(AlarmScheduler.EXTRA_LABEL, label),
            flags
        )
        fun action(a: String, code: Int) = PendingIntent.getService(
            this, code,
            Intent(this, AlarmService::class.java).setAction(a)
                .putExtra(AlarmScheduler.EXTRA_ID, id).putExtra(AlarmScheduler.EXTRA_LABEL, label),
            flags
        )
        val b = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(label)
            .setContentText(LocalTime.now().format(DateTimeFormatter.ofPattern("h:mm a")))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setFullScreenIntent(ring, true)
            .setContentIntent(ring)
        if (id != AlarmScheduler.TIMER_ID) b.addAction(0, "Snooze", action(ACTION_SNOOZE, 1))
        b.addAction(0, if (id == AlarmScheduler.TIMER_ID) "Stop" else "Dismiss", action(ACTION_DISMISS, 2))
        ServiceCompat.startForeground(this, 1, b.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)

        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MRAlarm:ring").apply { acquire(11 * 60_000L) }

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        player = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(attrs)
                val uri = RingtoneManager.getActualDefaultRingtoneUri(this@AlarmService, RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                setDataSource(this@AlarmService, uri)
                isLooping = true
                prepare()
                start()
            }
        }.getOrNull()

        val vibrate = AlarmStore.load(this).firstOrNull { it.id == id }?.vibrate ?: true
        if (vibrate) {
            @Suppress("DEPRECATION")
            getSystemService(Vibrator::class.java)
                ?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 700, 500), 0), attrs)
        }
        handler.removeCallbacks(timeout)
        handler.postDelayed(timeout, 10 * 60_000L)   // auto-stop after 10 minutes
    }

    private fun releaseMedia() {
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
        getSystemService(Vibrator::class.java)?.cancel()
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
    }

    private fun stopRinging() {
        handler.removeCallbacks(timeout)
        releaseMedia()
        active.value = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(timeout)
        releaseMedia()
        active.value = false
        super.onDestroy()
    }
}

/** Full-screen ringing UI shown over the lock screen. */
class RingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()
        val id = intent.getIntExtra(AlarmScheduler.EXTRA_ID, 0)
        val label = intent.getStringExtra(AlarmScheduler.EXTRA_LABEL) ?: "Alarm"
        fun send(action: String) = startService(
            Intent(this, AlarmService::class.java).setAction(action)
                .putExtra(AlarmScheduler.EXTRA_ID, id).putExtra(AlarmScheduler.EXTRA_LABEL, label)
        )
        setContent {
            MRTheme(dark = true) {
                LaunchedEffect(Unit) { AlarmService.active.collect { if (!it) finish() } }
                RingScreen(
                    label = label,
                    isTimer = id == AlarmScheduler.TIMER_ID,
                    onSnooze = { send(AlarmService.ACTION_SNOOZE) },
                    onDismiss = { send(AlarmService.ACTION_DISMISS) },
                )
            }
        }
    }
}

@Composable
fun RingScreen(label: String, isTimer: Boolean, onSnooze: () -> Unit, onDismiss: () -> Unit) {
    val now by produceState(LocalTime.now()) { while (true) { value = LocalTime.now(); delay(1000) } }
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 1f, targetValue = 1.18f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "scale",
    )
    Column(
        Modifier.fillMaxSize().background(Color.Black).systemBarsPadding().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        Box(
            Modifier.size(120.dp).scale(pulse).clip(CircleShape).background(MRBlue.copy(alpha = 0.25f)),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Alarm, null, tint = MRBlue, modifier = Modifier.size(56.dp)) }
        Spacer(Modifier.height(32.dp))
        Text(now.format(DateTimeFormatter.ofPattern("h:mm")), color = Color.White, fontSize = 84.sp, fontWeight = FontWeight.Bold)
        Text(label, color = Color.White.copy(alpha = 0.7f), fontSize = 22.sp)
        Spacer(Modifier.weight(1f))
        if (!isTimer) {
            OutlinedButton(
                onClick = onSnooze,
                modifier = Modifier.fillMaxWidth().height(64.dp),
                shape = RoundedCornerShape(32.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
            ) { Text("Snooze · ${AlarmService.SNOOZE_MIN} min", fontSize = 18.sp) }
            Spacer(Modifier.height(12.dp))
        }
        Button(
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth().height(72.dp),
            shape = RoundedCornerShape(36.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MRBlue),
        ) { Text(if (isTimer) "Stop" else "Dismiss", fontSize = 20.sp, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(12.dp))
    }
}
