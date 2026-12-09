package com.mr.alarmclock

import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.graphics.PixelFormat
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

class AlarmService : Service() {
    companion object {
        const val ACTION_DISMISS = "com.mr.alarmclock.DISMISS"
        const val ACTION_SNOOZE = "com.mr.alarmclock.SNOOZE"
        val active = MutableStateFlow(false)
    }

    private var player: MediaPlayer? = null
    private var anchor: View? = null
    private var ringIntent: Intent? = null
    private var retries = 0
    private val retry = object : Runnable {
        override fun run() {
            // the phone may only allow the alarm screen a moment later (screen just woke up): try again a few times
            if (!active.value || RingLog.shownSinceFire(this@AlarmService) || retries >= 4) return
            retries++
            ringIntent?.let { runCatching { startActivity(it) } }
            handler.postDelayed(this, 2500L)
        }
    }
    private var wakeLock: PowerManager.WakeLock? = null
    private var curId = 0
    private var curLabel = "Alarm"
    private val handler = Handler(Looper.getMainLooper())
    private val timeout = Runnable {
        if (curId != AlarmScheduler.TIMER_ID) Notifs.showMissed(this, curId, curLabel)
        stopRinging()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) { stopSelf(); return START_NOT_STICKY }
        val id = intent.getIntExtra(AlarmScheduler.EXTRA_ID, 0)
        val label = intent.getStringExtra(AlarmScheduler.EXTRA_LABEL) ?: "Alarm"
        val used = intent.getIntExtra(AlarmScheduler.EXTRA_USED, 0)   // how many times this ring was already snoozed
        when (intent.action) {
            ACTION_DISMISS -> stopRinging()
            ACTION_SNOOZE -> {
                val customMinutes = intent.getIntExtra(AlarmScheduler.EXTRA_SNOOZE_MIN, 0)
                val m = if (customMinutes > 0) customMinutes else (AlarmStore.load(this).firstOrNull { it.id == id }?.snoozeMin?.takeIf { it > 0 } ?: 10)
                AlarmScheduler.scheduleSnooze(this, id, label, m, used + 1)
                stopRinging()
            }
            else -> startRinging(id, label, used)
        }
        return START_NOT_STICKY
    }

    private fun startRinging(id: Int, label: String, used: Int) {
        releaseMedia()
        curId = id; curLabel = label
        active.value = true
        val alarm = AlarmStore.load(this).firstOrNull { it.id == id }
        val isTimer = id == AlarmScheduler.TIMER_ID
        Notifs.ensureChannels(this)

        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val ringIntent = Intent(this, RingActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(AlarmScheduler.EXTRA_ID, id).putExtra(AlarmScheduler.EXTRA_LABEL, label)
            .putExtra(AlarmScheduler.EXTRA_USED, used)
        val ring = PendingIntent.getActivity(this, 0, ringIntent, flags)
        fun action(a: String, code: Int) = PendingIntent.getService(
            this, code,
            Intent(this, AlarmService::class.java).setAction(a)
                .putExtra(AlarmScheduler.EXTRA_ID, id).putExtra(AlarmScheduler.EXTRA_LABEL, label)
                .putExtra(AlarmScheduler.EXTRA_USED, used),
            flags
        )
        val timeText = LocalTime.now().format(DateTimeFormatter.ofPattern(if (Prefs.use24(this)) "HH:mm" else "h:mm a"))
        val b = NotificationCompat.Builder(this, Notifs.CH_RING)
            .setSmallIcon(R.drawable.ic_stat_alarm)
            .setContentTitle(label)
            .setContentText(timeText)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setFullScreenIntent(ring, true)
            .setContentIntent(ring)
        val snoozeMinutes = if (isTimer) 0 else alarm?.snoozeMin ?: 10
        val canSnooze = snoozeMinutes > 0 && used < (alarm?.snoozeCount ?: 3)
        if (canSnooze) b.addAction(0, "Snooze $snoozeMinutes min", action(ACTION_SNOOZE, 1))
        b.addAction(0, if (isTimer) "Stop" else "Dismiss", action(ACTION_DISMISS, 2))
        ServiceCompat.startForeground(this, 1, b.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)

        // Open the alarm screen directly as well. The notification's full-screen intent is the normal route; this second
        // route is what makes it appear on phones that block full-screen intents (needs "Display over other apps").
        showAnchor()
        val direct = runCatching { startActivity(ringIntent) }.fold({ "ok" }, { "failed (${it.javaClass.simpleName})" })
        RingLog.fired(this, id, direct)
        this.ringIntent = ringIntent
        retries = 0
        handler.removeCallbacks(retry)
        handler.postDelayed(retry, 2000L)

        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MRAlarm:ring").apply { acquire(11 * 60_000L) }

        // turn the screen on even if the full-screen intent is not allowed (heads-up with Snooze/Dismiss then shows)
        @Suppress("DEPRECATION")
        getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "MRAlarm:screen")
            .acquire(15_000L)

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
        handler.postDelayed(timeout, 10 * 60_000L)   // auto-stop after 10 minutes -> "Missed alarm"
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

    /** 1x1 invisible overlay window: while it is visible Android lets this app start the alarm screen from the background. */
    private fun showAnchor() {
        if (anchor != null || !Settings.canDrawOverlays(this)) return
        val lp = WindowManager.LayoutParams(
            1, 1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START }
        val v = View(this)
        runCatching { getSystemService(WindowManager::class.java).addView(v, lp); anchor = v }
    }

    private fun hideAnchor() {
        anchor?.let { v -> runCatching { getSystemService(WindowManager::class.java).removeView(v) } }
        anchor = null
    }

    private fun stopRinging() {
        handler.removeCallbacks(timeout)
        handler.removeCallbacks(retry)
        hideAnchor()
        releaseMedia()
        active.value = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(timeout)
        handler.removeCallbacks(retry)
        hideAnchor()
        releaseMedia()
        active.value = false
        super.onDestroy()
    }
}

/** Full-screen ringing UI shown over the lock screen. */
class RingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        RingLog.shown(this)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()
        val id = intent.getIntExtra(AlarmScheduler.EXTRA_ID, 0)
        val label = intent.getStringExtra(AlarmScheduler.EXTRA_LABEL) ?: "Alarm"
        val isTimer = id == AlarmScheduler.TIMER_ID
        val used = intent.getIntExtra(AlarmScheduler.EXTRA_USED, 0)
        val alarmNow = AlarmStore.load(this).firstOrNull { it.id == id }
        val snoozeLen = alarmNow?.snoozeMin ?: 10
        val snooze = if (!isTimer && snoozeLen > 0 && used < (alarmNow?.snoozeCount ?: 3)) snoozeLen else 0
        val use24 = Prefs.use24(this)
        fun send(action: String, customMin: Int = 0) = startService(
            Intent(this, AlarmService::class.java).setAction(action)
                .putExtra(AlarmScheduler.EXTRA_ID, id).putExtra(AlarmScheduler.EXTRA_LABEL, label)
                .putExtra(AlarmScheduler.EXTRA_USED, used)
                .apply { if (customMin > 0) putExtra(AlarmScheduler.EXTRA_SNOOZE_MIN, customMin) }
        )
        setContent {
            MRTheme(dark = true) {
                LaunchedEffect(Unit) { AlarmService.active.collect { if (!it) finish() } }
                RingScreen(
                    label = label, isTimer = isTimer, snoozeMin = snooze, use24 = use24,
                    onSnooze = { min -> send(AlarmService.ACTION_SNOOZE, min) },
                    onDismiss = { send(AlarmService.ACTION_DISMISS) },
                )
            }
        }
    }
}

@Composable
fun RingScreen(
    label: String, isTimer: Boolean, snoozeMin: Int, use24: Boolean,
    onSnooze: (Int) -> Unit, onDismiss: () -> Unit,
) {
    val now by produceState(LocalTime.now()) { while (true) { value = LocalTime.now(); delay(1000) } }
    var currentSnoozeMin by rememberSaveable { mutableIntStateOf(if (snoozeMin > 0) snoozeMin else 10) }
    val inf = rememberInfiniteTransition(label = "ring")
    // bell shakes "ring ring" then rests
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
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessLow)) }

    Column(
        Modifier.fillMaxSize().background(Color.Black).systemBarsPadding().padding(horizontal = 24.dp, vertical = 20.dp)
            .graphicsLayer { alpha = enter.value.coerceIn(0f, 1f); translationY = (1f - enter.value) * 80f },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(24.dp))
        Text(
            LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM")),
            color = Color.White.copy(alpha = 0.6f), fontSize = 18.sp,
        )
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                now.format(DateTimeFormatter.ofPattern(if (use24) "HH:mm" else "h:mm")),
                color = Color.White, fontSize = 92.sp, fontWeight = FontWeight.Light,
            )
            if (!use24) Text(
                now.format(DateTimeFormatter.ofPattern("a")), color = Color.White.copy(alpha = 0.7f),
                fontSize = 24.sp, modifier = Modifier.padding(start = 8.dp, bottom = 18.dp),
            )
        }
        Text(label, color = Color.White.copy(alpha = 0.85f), fontSize = 22.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(230.dp), contentAlignment = Alignment.Center) {
            for (w in listOf(wave1, wave2)) {
                Box(
                    Modifier.size(120.dp)
                        .graphicsLayer { scaleX = 1f + w * 0.9f; scaleY = 1f + w * 0.9f; alpha = (1f - w) * 0.32f }
                        .clip(CircleShape).background(MRBlue)
                )
            }
            Box(Modifier.size(120.dp).clip(CircleShape).background(MRBlue.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Alarm, null, tint = MRBlue, modifier = Modifier.size(58.dp).rotate(shake))
            }
        }
        Spacer(Modifier.weight(1f))
        if (snoozeMin > 0) {
            SnoozeButton(
                minutes = currentSnoozeMin,
                onMinus = { if (currentSnoozeMin > 1) currentSnoozeMin-- },
                onPlus = { if (currentSnoozeMin < 60) currentSnoozeMin++ },
                onSnooze = { onSnooze(currentSnoozeMin) },
            )
            Spacer(Modifier.height(14.dp))
        }
        SlideToDismiss(if (isTimer) "Slide to stop" else "Slide to dismiss", onDismiss)
        Spacer(Modifier.height(8.dp))
    }
}

/** Drag the blue handle to the right to dismiss; springs back if released early. */
@Composable
fun SlideToDismiss(text: String, onDone: () -> Unit) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    var done by remember { mutableStateOf(false) }
    val pulse by rememberInfiniteTransition(label = "hint").animateFloat(
        0.55f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "hintAlpha",
    )
    val thumb = 64.dp
    BoxWithConstraints(Modifier.fillMaxWidth().height(76.dp).clip(RoundedCornerShape(38.dp)).background(Color.White.copy(alpha = 0.12f))) {
        val maxPx = with(density) { (maxWidth - thumb - 12.dp).toPx() }
        val frac = (offset.value / maxPx).coerceIn(0f, 1f)
        Text(
            text, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.align(Alignment.Center).graphicsLayer { alpha = pulse * (1f - frac * 1.6f).coerceIn(0f, 1f) },
        )
        Box(
            Modifier.padding(6.dp).offset { IntOffset(offset.value.roundToInt(), 0) }
                .size(thumb).clip(CircleShape).background(MRBlue)
                .pointerInput(maxPx) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            scope.launch {
                                if (offset.value > maxPx * 0.8f && !done) {
                                    done = true
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    offset.animateTo(maxPx, spring())
                                    onDone()
                                } else offset.animateTo(0f, spring(Spring.DampingRatioMediumBouncy))
                            }
                        },
                        onDragCancel = { scope.launch { offset.animateTo(0f) } },
                    ) { change, drag ->
                        change.consume()
                        scope.launch { offset.snapTo((offset.value + drag).coerceIn(0f, maxPx)) }
                    }
                },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.ChevronRight, null, tint = Color.White, modifier = Modifier.size(34.dp)) }
    }
}

/** Two-line snooze button with (-) and (+) controls to adjust snooze duration live. */
@Composable
fun SnoozeButton(
    minutes: Int,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    onSnooze: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Row(
        Modifier.fillMaxWidth().height(84.dp).clip(RoundedCornerShape(42.dp)).background(Color.White.copy(alpha = 0.14f)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onMinus()
            },
            modifier = Modifier
                .padding(start = 10.dp)
                .size(60.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.15f)),
        ) {
            Icon(Icons.Rounded.Remove, contentDescription = "Decrease Snooze", tint = Color.White, modifier = Modifier.size(28.dp))
        }
        Column(
            Modifier.weight(1f).fillMaxHeight()
                .clickable { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onSnooze() },
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Text("Snooze", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(if (minutes == 1) "1 minute" else "$minutes minutes", color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp)
        }
        IconButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onPlus()
            },
            modifier = Modifier
                .padding(end = 10.dp)
                .size(60.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.15f)),
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "Increase Snooze", tint = Color.White, modifier = Modifier.size(28.dp))
        }
    }
}
