package com.mr.alarmclock

import android.content.Context
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// ============================ shared ring ============================

@Composable
fun ProgressRing(progress: Float, modifier: Modifier = Modifier, stroke: Dp = 10.dp) {
    val cs = MaterialTheme.colorScheme
    val track = cs.surfaceContainerHigh
    val color = cs.primary
    Canvas(modifier) {
        val sw = stroke.toPx()
        val d = size.minDimension - sw
        val tl = Offset((size.width - d) / 2f, (size.height - d) / 2f)
        drawArc(track, 0f, 360f, false, topLeft = tl, size = Size(d, d), style = Stroke(sw))
        val sweep = 360f * progress.coerceIn(0f, 1f)
        if (sweep > 0.5f) {
            drawArc(color, -90f, sweep, false, topLeft = tl, size = Size(d, d), style = Stroke(sw, cap = StrokeCap.Round))
            val a = Math.toRadians(-90.0 + sweep)
            drawCircle(
                Color.White, sw * 0.2f,
                Offset(center.x + (d / 2f * cos(a)).toFloat(), center.y + (d / 2f * sin(a)).toFloat()),
            )
        }
    }
}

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
fun WorldClockScreen(adding: Boolean, onAddingChange: (Boolean) -> Unit) {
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
    val now by produceState(Instant.now()) { while (true) { value = Instant.now(); delay(1000) } }
    val local = ZoneId.systemDefault()
    val lt = now.atZone(local)
    val hm = DateTimeFormatter.ofPattern(if (use24) "HH:mm" else "h:mm")
    val ap = DateTimeFormatter.ofPattern("a")

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { ScreenTitle("World Clock") }
        item {
            Column(Modifier.fillMaxWidth().staggerIn(0), horizontalAlignment = Alignment.CenterHorizontally) {
                AnalogClock(local, Modifier.size(210.dp))
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(lt.format(hm), fontSize = 40.sp, fontWeight = FontWeight.SemiBold)
                    if (!use24) Text(lt.format(ap), fontSize = 17.sp, modifier = Modifier.padding(start = 6.dp, bottom = 6.dp))
                }
                Text(lt.format(DateTimeFormatter.ofPattern("EEEE, d MMMM")), color = cs.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
            }
        }
        itemsIndexed(zones.toList(), key = { _, z -> z }) { idx, z ->
            val zone = ZoneId.of(z)
            val t = now.atZone(zone)
            Row(
                Modifier.animateItem().staggerIn(idx + 1).padding(horizontal = 16.dp).fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp)).background(cs.surfaceContainer)
                    .padding(start = 24.dp, top = 16.dp, bottom = 16.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(cityName(z), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Text(relText(now, zone, local), fontSize = 14.sp, color = cs.onSurfaceVariant)
                }
                Text(t.format(hm), fontSize = 34.sp, fontWeight = FontWeight.SemiBold)
                if (!use24) Text(t.format(ap), fontSize = 15.sp, modifier = Modifier.padding(start = 4.dp, top = 12.dp))
                IconButton({ zones.remove(z); save() }) {
                    Icon(Icons.Rounded.Close, "Remove", tint = cs.onSurfaceVariant)
                }
            }
        }
    }

    if (adding) {
        ModalBottomSheet(onDismissRequest = { onAddingChange(false) }, containerColor = cs.surfaceContainerLow) {
            Text("Add city", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp))
            LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
                items(ZONES.filter { it !in zones }, key = { it }) { z ->
                    Row(
                        Modifier.fillMaxWidth().clickable { zones.add(z); save(); onAddingChange(false) }.padding(horizontal = 28.dp, vertical = 16.dp),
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

@Composable
fun StopwatchScreen(sw: StopwatchState) {
    val cs = MaterialTheme.colorScheme
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(sw.running) { while (sw.running) withFrameNanos { frame = it } }
    val ms = run { frame; sw.elapsed() }
    val laps = sw.laps.toList()
    val shown = fmtSw(ms)

    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Stopwatch")
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            ProgressRing((ms % 60_000) / 60_000f, Modifier.size(280.dp), stroke = 10.dp)
            Text(
                buildAnnotatedString {
                    append(shown.substringBeforeLast('.'))
                    withStyle(SpanStyle(fontSize = 26.sp, color = cs.onSurfaceVariant)) { append("." + shown.substringAfterLast('.')) }
                },
                style = TextStyle(fontSize = 54.sp, fontWeight = FontWeight.Light, fontFeatureSettings = "tnum", color = cs.onSurface),
            )
        }
        Spacer(Modifier.height(12.dp))
        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp)) {
            itemsIndexed(laps, key = { i, _ -> laps.size - i }) { i, total ->
                val lapTime = total - (laps.getOrNull(i + 1) ?: 0L)
                Row(Modifier.animateItem().fillMaxWidth().padding(vertical = 12.dp)) {
                    Text("Lap ${laps.size - i}", Modifier.weight(1f), color = cs.onSurfaceVariant)
                    Text(fmtSw(lapTime), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(end = 20.dp))
                    Text(fmtSw(total), color = cs.onSurfaceVariant)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Crossfade(sw.running, Modifier.weight(1f), label = "left") { running ->
                if (running) PillButton("Lap", cs.surfaceContainerHigh, cs.onSurface, Modifier.fillMaxWidth()) { sw.lap() }
                else PillButton("Reset", cs.surfaceContainerHigh, cs.onSurface, Modifier.fillMaxWidth(), enabled = ms > 0) { sw.reset() }
            }
            Crossfade(sw.running, Modifier.weight(1f), label = "right") { running ->
                if (running) PillButton("Stop", Color(0xFFFF4D5A), Color.White, Modifier.fillMaxWidth()) { sw.toggle() }
                else PillButton("Start", cs.primary, Color.White, Modifier.fillMaxWidth()) { sw.toggle() }
            }
        }
    }
}

// ============================ TIMER ============================

@Composable
fun TimerScreen(t: TimerState) {
    val cs = MaterialTheme.colorScheme
    val use24 = LocalUse24h.current
    val tick by produceState(0L) { while (true) { value = System.currentTimeMillis(); t.sync(); delay(100) } }
    val left = run { tick; t.leftMs() }

    var h by remember { mutableIntStateOf(0) }
    var m by remember { mutableIntStateOf(5) }
    var s by remember { mutableIntStateOf(0) }
    var wheelKey by remember { mutableIntStateOf(0) }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Timer")
        AnimatedContent(
            targetState = t.idle,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            transitionSpec = {
                (scaleIn(spring(stiffness = Spring.StiffnessMediumLow), initialScale = 0.88f) + fadeIn()) togetherWith
                    (scaleOut(targetScale = 1.08f) + fadeOut())
            },
            label = "timerMode",
        ) { idle ->
            if (idle) {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(Modifier.padding(top = 8.dp)) {
                        listOf("Hours", "Minutes", "Seconds").forEach {
                            Text(it, Modifier.width(96.dp), color = cs.onSurfaceVariant, fontSize = 14.sp,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                    key(wheelKey) {
                        Box(Modifier.fillMaxWidth().height(260.dp), contentAlignment = Alignment.Center) {
                            Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(52.dp).clip(RoundedCornerShape(26.dp)).background(cs.surfaceContainerHigh))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                Wheel(24, h, { it.toString().padStart(2, '0') }, { h = it }, Modifier.width(96.dp))
                                Wheel(60, m, { it.toString().padStart(2, '0') }, { m = it }, Modifier.width(96.dp))
                                Wheel(60, s, { it.toString().padStart(2, '0') }, { s = it }, Modifier.width(96.dp))
                            }
                        }
                    }
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf(1, 3, 5, 10, 15).forEach { min ->
                            Box(
                                Modifier.clip(RoundedCornerShape(20.dp)).background(cs.surfaceContainer)
                                    .clickable { h = 0; m = min; s = 0; wheelKey++ }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                            ) { Text("$min:00", fontWeight = FontWeight.Medium) }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    val total = (h * 3600L + m * 60L + s) * 1000L
                    PillButton(
                        "Start", cs.primary, Color.White,
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), enabled = total > 0,
                    ) { t.start(total) }
                }
            } else {
                val progress by animateFloatAsState(
                    if (t.totalMs > 0) left.toFloat() / t.totalMs else 0f,
                    tween(150, easing = LinearEasing), label = "progress",
                )
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.padding(top = 8.dp).size(300.dp), contentAlignment = Alignment.Center) {
                        ProgressRing(progress, Modifier.fillMaxSize(), stroke = 10.dp)
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                fmtDuration(left),
                                style = TextStyle(fontSize = 58.sp, fontWeight = FontWeight.Light, fontFeatureSettings = "tnum", color = cs.onSurface),
                            )
                            if (t.running) {
                                val end = Instant.ofEpochMilli(t.endAt).atZone(ZoneId.systemDefault())
                                    .format(DateTimeFormatter.ofPattern(if (use24) "HH:mm" else "h:mm a"))
                                Text("Ends at $end", color = cs.onSurfaceVariant, fontSize = 14.sp)
                            } else Text("Paused", color = cs.onSurfaceVariant, fontSize = 14.sp)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Box(
                        Modifier.clip(RoundedCornerShape(20.dp)).background(cs.surfaceContainer)
                            .clickable { t.addMinute() }.padding(horizontal = 20.dp, vertical = 10.dp),
                    ) { Text("+1:00", fontWeight = FontWeight.SemiBold, color = cs.primary) }
                    Spacer(Modifier.weight(1f))
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        PillButton("Cancel", cs.surfaceContainerHigh, cs.onSurface, Modifier.weight(1f)) { t.cancel() }
                        Crossfade(t.running, Modifier.weight(1f), label = "pauseResume") { running ->
                            if (running) PillButton("Pause", Color(0xFFFF9F0A), Color.White, Modifier.fillMaxWidth()) { t.pause() }
                            else PillButton("Resume", cs.primary, Color.White, Modifier.fillMaxWidth()) { t.resume() }
                        }
                    }
                }
            }
        }
    }
}
