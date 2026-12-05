package com.mr.alarmclock

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.max

// ============================ WORLD CLOCK ============================

private val ZONES = listOf(
    "Asia/Baghdad", "Asia/Dubai", "Asia/Riyadh", "Europe/Istanbul", "Africa/Cairo", "Europe/London",
    "Europe/Paris", "Europe/Berlin", "Europe/Madrid", "Europe/Moscow", "America/New_York", "America/Chicago",
    "America/Los_Angeles", "America/Toronto", "America/Sao_Paulo", "Asia/Tehran", "Asia/Karachi",
    "Asia/Kolkata", "Asia/Singapore", "Asia/Shanghai", "Asia/Tokyo", "Asia/Seoul", "Australia/Sydney",
    "Pacific/Auckland", "Africa/Johannesburg",
)

private fun cityName(zone: String) = zone.substringAfter('/').replace('_', ' ')

private fun relText(now: Instant, zone: ZoneId, local: ZoneId): String {
    val zt = now.atZone(zone)
    val lt = now.atZone(local)
    val dd = ChronoUnit.DAYS.between(lt.toLocalDate(), zt.toLocalDate())
    val day = when (dd) { 0L -> "Today"; 1L -> "Tomorrow"; -1L -> "Yesterday"; else -> "" }
    val diffMin = (zt.offset.totalSeconds - lt.offset.totalSeconds) / 60
    if (diffMin == 0) return "$day, same time"
    val a = abs(diffMin)
    val off = (if (diffMin > 0) "+" else "-") + (a / 60) + (if (a % 60 != 0) ":" + (a % 60).toString().padStart(2, '0') else "") + " hrs"
    return "$day, $off"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorldClockScreen() {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val use24 = LocalUse24h.current
    val prefs = remember { ctx.getSharedPreferences("mr_world", Context.MODE_PRIVATE) }
    val zones = remember {
        mutableStateListOf<String>().apply {
            addAll((prefs.getString("zones", null) ?: "Europe/London,America/New_York,Asia/Tokyo,Asia/Dubai")
                .split(",").filter { it.isNotBlank() })
        }
    }
    fun save() = prefs.edit().putString("zones", zones.joinToString(",")).apply()
    var adding by remember { mutableStateOf(false) }
    val now by produceState(Instant.now()) { while (true) { value = Instant.now(); delay(1000) } }
    val local = ZoneId.systemDefault()
    val lt = now.atZone(local)
    val hm = DateTimeFormatter.ofPattern(if (use24) "HH:mm" else "h:mm")
    val ap = DateTimeFormatter.ofPattern("a")

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(Modifier.padding(horizontal = 8.dp, vertical = 24.dp)) {
                    Text("World Clock", color = cs.onSurfaceVariant, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(lt.format(hm), fontSize = 56.sp, fontWeight = FontWeight.Bold)
                        if (!use24) Text(lt.format(ap), fontSize = 20.sp, modifier = Modifier.padding(start = 8.dp, bottom = 10.dp))
                    }
                    Text(lt.format(DateTimeFormatter.ofPattern("EEEE, d MMMM")), color = cs.onSurfaceVariant)
                }
            }
            itemsIndexed(zones.toList(), key = { _, z -> z }) { idx, z ->
                val zone = ZoneId.of(z)
                val t = now.atZone(zone)
                Card(
                    modifier = Modifier.animateItem().staggerIn(idx).fillMaxWidth(),
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer),
                ) {
                    Row(Modifier.padding(start = 24.dp, top = 16.dp, bottom = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(cityName(z), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Text(relText(now, zone, local), fontSize = 14.sp, color = cs.onSurfaceVariant)
                        }
                        Text(t.format(hm), fontSize = 34.sp, fontWeight = FontWeight.Bold)
                        if (!use24) Text(t.format(ap), fontSize = 15.sp, modifier = Modifier.padding(start = 4.dp, top = 12.dp))
                        IconButton({ zones.remove(z); save() }) {
                            Icon(Icons.Rounded.Close, "Remove", tint = cs.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        PopFab(onClick = { adding = true }, contentDescription = "Add city")
    }

    if (adding) {
        ModalBottomSheet(onDismissRequest = { adding = false }, containerColor = cs.surfaceContainerLow) {
            LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
                items(ZONES.filter { it !in zones }, key = { it }) { z ->
                    Row(
                        Modifier.fillMaxWidth().clickable { zones.add(z); save(); adding = false }.padding(horizontal = 28.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(cityName(z), Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.Medium)
                        Text(ZoneId.of(z).rules.getOffset(Instant.now()).id, color = cs.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

// ============================ STOPWATCH ============================

class StopwatchState {
    var running by mutableStateOf(false)
    var accumulated by mutableLongStateOf(0L)
    private var mark = 0L
    val laps = mutableStateListOf<Long>()          // cumulative totals, newest first

    fun elapsed(): Long = if (running) accumulated + (System.nanoTime() - mark) / 1_000_000 else accumulated
    fun toggle() {
        if (running) { accumulated = elapsed(); running = false } else { mark = System.nanoTime(); running = true }
    }
    fun lap() { laps.add(0, elapsed()) }
    fun reset() { running = false; accumulated = 0L; laps.clear() }
}

private fun fmtSw(ms: Long): String {
    val cs = (ms / 10) % 100
    val s = (ms / 1000) % 60
    val m = (ms / 60_000) % 60
    val h = ms / 3_600_000
    fun p(v: Long) = v.toString().padStart(2, '0')
    return if (h > 0) "$h:${p(m)}:${p(s)}.${p(cs)}" else "${p(m)}:${p(s)}.${p(cs)}"
}

/** Round button: squishes when pressed and smoothly cross-fades its colour. */
@Composable
fun CircleBtn(text: String, bg: Color, fg: Color, enabled: Boolean = true, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val sc by animateFloatAsState(
        if (pressed) 0.9f else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), label = "btn",
    )
    val color by animateColorAsState(bg.copy(alpha = if (enabled) 1f else 0.4f), label = "btnColor")
    Box(
        Modifier.size(92.dp).graphicsLayer { scaleX = sc; scaleY = sc }.clip(CircleShape).background(color)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress); onClick()
            },
        contentAlignment = Alignment.Center,
    ) { Text(text, color = fg, fontWeight = FontWeight.Bold, fontSize = 17.sp) }
}

@Composable
fun StopwatchScreen(sw: StopwatchState) {
    val cs = MaterialTheme.colorScheme
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(sw.running) { while (sw.running) withFrameNanos { frame = it } }
    val ms = run { frame; sw.elapsed() }
    // time text gently brightens while running
    val timeColor by animateColorAsState(if (sw.running) cs.onSurface else cs.onSurface.copy(alpha = 0.75f), label = "swColor")

    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Stopwatch", color = cs.onSurfaceVariant, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.Start).padding(top = 32.dp, start = 8.dp))
        Spacer(Modifier.height(40.dp))
        Text(fmtSw(ms), style = TextStyle(fontSize = 68.sp, fontWeight = FontWeight.Light, fontFeatureSettings = "tnum", color = timeColor))
        Spacer(Modifier.height(36.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Crossfade(sw.running, label = "left") { running ->
                if (running) CircleBtn("Lap", cs.surfaceContainerHigh, cs.onSurface) { sw.lap() }
                else CircleBtn("Reset", cs.surfaceContainerHigh, cs.onSurface, enabled = ms > 0) { sw.reset() }
            }
            Crossfade(sw.running, label = "right") { running ->
                if (running) CircleBtn("Stop", Color(0xFFFF5A5F), Color.White) { sw.toggle() }
                else CircleBtn("Start", cs.primary, Color.White) { sw.toggle() }
            }
        }
        Spacer(Modifier.height(24.dp))
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(sw.laps.size, key = { sw.laps[it] }) { i ->
                val total = sw.laps[i]
                val lapTime = total - (sw.laps.getOrNull(i + 1) ?: 0L)
                Row(Modifier.animateItem().fillMaxWidth().padding(vertical = 12.dp, horizontal = 8.dp)) {
                    Text("Lap ${sw.laps.size - i}", Modifier.weight(1f), color = cs.onSurfaceVariant)
                    Text(fmtSw(lapTime), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(end = 20.dp))
                    Text(fmtSw(total), color = cs.onSurfaceVariant)
                }
            }
        }
    }
}

// ============================ TIMER ============================

class TimerState(private val ctx: Context) {
    private val p = ctx.getSharedPreferences("mr_timer", Context.MODE_PRIVATE)
    var totalMs by mutableLongStateOf(p.getLong("total", 0L))
    var endAt by mutableLongStateOf(p.getLong("end", 0L))
    var pausedLeft by mutableLongStateOf(p.getLong("left", 0L))

    val running get() = endAt > 0L
    val paused get() = !running && pausedLeft > 0L
    val idle get() = !running && !paused

    private fun save() = p.edit().putLong("total", totalMs).putLong("end", endAt).putLong("left", pausedLeft).apply()
    fun leftMs(): Long = if (running) max(endAt - System.currentTimeMillis(), 0L) else pausedLeft

    fun start(ms: Long) {
        totalMs = ms; pausedLeft = 0L; endAt = System.currentTimeMillis() + ms; save()
        AlarmScheduler.scheduleTimer(ctx, endAt)
    }
    fun pause() {
        pausedLeft = leftMs(); endAt = 0L; save(); AlarmScheduler.cancelTimer(ctx)
    }
    fun resume() {
        endAt = System.currentTimeMillis() + pausedLeft; pausedLeft = 0L; save()
        AlarmScheduler.scheduleTimer(ctx, endAt)
    }
    fun cancel() { endAt = 0L; pausedLeft = 0L; totalMs = 0L; save(); AlarmScheduler.cancelTimer(ctx) }
    /** Timer elapsed: the alarm service rings by itself, just reset the UI state. */
    fun finish() { endAt = 0L; pausedLeft = 0L; totalMs = 0L; save() }
}

private fun fmtTimer(ms: Long): String {
    val s = (ms + 999) / 1000
    fun p(v: Long) = v.toString().padStart(2, '0')
    return if (s >= 3600) "${s / 3600}:${p((s % 3600) / 60)}:${p(s % 60)}" else "${p(s / 60)}:${p(s % 60)}"
}

@Composable
fun TimerScreen(t: TimerState) {
    val cs = MaterialTheme.colorScheme
    val tick by produceState(0L) { while (true) { value = System.currentTimeMillis(); delay(100) } }
    val left = run { tick; t.leftMs() }
    if (t.running && left <= 0L) LaunchedEffect(Unit) { t.finish() }

    var h by remember { mutableIntStateOf(0) }
    var m by remember { mutableIntStateOf(5) }
    var s by remember { mutableIntStateOf(0) }

    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Timer", color = cs.onSurfaceVariant, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.Start).padding(top = 32.dp, start = 8.dp))
        Spacer(Modifier.weight(1f))
        AnimatedContent(
            targetState = t.idle,
            transitionSpec = {
                (scaleIn(spring(stiffness = Spring.StiffnessMediumLow), initialScale = 0.85f) + fadeIn()) togetherWith
                    (scaleOut(targetScale = 1.1f) + fadeOut())
            },
            label = "timerMode",
        ) { idle ->
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (idle) {
                    Box(Modifier.fillMaxWidth().height(168.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(20.dp)).background(cs.surfaceContainerHigh))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            Wheel(24, h, { it.toString() }, { h = it }, Modifier.width(72.dp))
                            Text("h", color = cs.onSurfaceVariant, modifier = Modifier.padding(end = 10.dp))
                            Wheel(60, m, { it.toString().padStart(2, '0') }, { m = it }, Modifier.width(72.dp))
                            Text("m", color = cs.onSurfaceVariant, modifier = Modifier.padding(end = 10.dp))
                            Wheel(60, s, { it.toString().padStart(2, '0') }, { s = it }, Modifier.width(72.dp))
                            Text("s", color = cs.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(48.dp))
                    val total = (h * 3600L + m * 60L + s) * 1000L
                    CircleBtn("Start", cs.primary, Color.White, enabled = total > 0) { t.start(total) }
                } else {
                    val progress by animateFloatAsState(
                        if (t.totalMs > 0) left.toFloat() / t.totalMs else 0f,
                        tween(150, easing = LinearEasing), label = "progress",
                    )
                    Box(Modifier.size(280.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxSize(), strokeWidth = 10.dp,
                            trackColor = cs.surfaceContainerHigh, strokeCap = StrokeCap.Round,
                        )
                        Text(fmtTimer(left), style = TextStyle(fontSize = 54.sp, fontWeight = FontWeight.Light, fontFeatureSettings = "tnum", color = cs.onSurface))
                    }
                    Spacer(Modifier.height(48.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        CircleBtn("Cancel", cs.surfaceContainerHigh, cs.onSurface) { t.cancel() }
                        Crossfade(t.running, label = "pauseResume") { running ->
                            if (running) CircleBtn("Pause", Color(0xFFFF9F0A), Color.White) { t.pause() }
                            else CircleBtn("Resume", cs.primary, Color.White) { t.resume() }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.weight(1.4f))
    }
}
