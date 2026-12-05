package com.mr.alarmclock

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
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
import androidx.compose.animation.core.*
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
        val alarm = AlarmStore.load(this).firstOrNull { it.id == id }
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
        val timeText = LocalTime.now().format(DateTimeFormatter.ofPattern(if (Prefs.use24(this)) "HH:mm" else "h:mm a"))
        val b = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(label)
            .setContentText(timeText)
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

        // 1) the song / ringtone chosen for this alarm, 2) device default alarm sound, 3) any default ringtone
        val candidates = buildList<Uri> {
            alarm?.soundUri?.takeIf { it.isNotBlank() }?.let { add(Uri.parse(it)) }
            RingtoneManager.getActualDefaultRingtoneUri(this@AlarmService, RingtoneManager.TYPE_ALARM)?.let { add(it) }
            add(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
            add(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
        }
        player = candidates.firstNotNullOfOrNull { play(it, attrs) }

        if (alarm?.vibrate != false) {
            @Suppress("DEPRECATION")
            getSystemService(Vibrator::class.java)
                ?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 700, 500), 0), attrs)
        }
        handler.removeCallbacks(timeout)
        handler.postDelayed(timeout, 10 * 60_000L)   // auto-stop after 10 minutes
    }

    private fun play(uri: Uri, attrs: AudioAttributes): MediaPlayer? {
        val mp = MediaPlayer()
        return try {
            mp.setAudioAttributes(attrs)
            mp.setDataSource(this, uri)
            mp.isLooping = true
            mp.prepare()
            mp.start()
            mp
        } catch (e: Exception) {
            mp.release()
            null
        }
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
        val use24 = Prefs.use24(this)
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
                    use24 = use24,
                    onSnooze = { send(AlarmService.ACTION_SNOOZE) },
                    onDismiss = { send(AlarmService.ACTION_DISMISS) },
                )
            }
        }
    }
}

@Composable
fun RingScreen(label: String, isTimer: Boolean, use24: Boolean, onSnooze: () -> Unit, onDismiss: () -> Unit) {
    val now by produceState(LocalTime.now()) { while (true) { value = LocalTime.now(); delay(1000) } }
    val inf = rememberInfiniteTransition(label = "ring")
    // bell shakes ("ring ring") then rests
    val shake by inf.animateFloat(
        0f, 0f,
        infiniteRepeatable(keyframes<Float> {
            durationMillis = 1500
            0f at 0; -16f at 90; 16f at 180; -16f at 270; 16f at 360; -10f at 450; 10f at 540; 0f at 630; 0f at 1500
        }),
        label = "shake",
    )
    // two expanding sound waves
    val wave1 by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "w1")
    val wave2 by inf.animateFloat(
        0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), initialStartOffset = StartOffset(900)), label = "w2",
    )
    // entrance
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessLow)) }

    Column(
        Modifier.fillMaxSize().background(Color.Black).systemBarsPadding().padding(28.dp)
            .graphicsLayer { alpha = enter.value.coerceIn(0f, 1f); translationY = (1f - enter.value) * 80f },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(150.dp), contentAlignment = Alignment.Center) {
            for (w in listOf(wave1, wave2)) {
                Box(
                    Modifier.size(110.dp)
                        .graphicsLayer { scaleX = 1f + w * 0.9f; scaleY = 1f + w * 0.9f; alpha = (1f - w) * 0.35f }
                        .clip(CircleShape).background(MRBlue)
                )
            }
            Box(Modifier.size(110.dp).clip(CircleShape).background(MRBlue.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Alarm, null, tint = MRBlue, modifier = Modifier.size(54.dp).rotate(shake))
            }
        }
        Spacer(Modifier.height(32.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                now.format(DateTimeFormatter.ofPattern(if (use24) "HH:mm" else "h:mm")),
                color = Color.White, fontSize = 84.sp, fontWeight = FontWeight.Bold,
            )
            if (!use24) Text(
                now.format(DateTimeFormatter.ofPattern("a")), color = Color.White.copy(alpha = 0.7f),
                fontSize = 24.sp, modifier = Modifier.padding(start = 8.dp, bottom = 16.dp),
            )
        }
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
