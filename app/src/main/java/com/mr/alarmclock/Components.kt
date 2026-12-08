package com.mr.alarmclock

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// ---------------------------------------------------------------- text helpers

fun dayName(i: Int): String = java.text.DateFormatSymbols.getInstance().shortWeekdays[i + 1]

fun daySummary(days: Int, alt: Int = 0): String {
    if (days == 0) return "Once"
    val mark = alt != 0 && alt != days
    val preset = when (days) { 127 -> "Every day"; 62 -> "Weekdays"; 65 -> "Weekends"; else -> null }
    val text = if (preset != null && !mark) preset
    else (0..6).filter { (days and (1 shl it)) != 0 }
        .joinToString(", ") { dayName(it) + if (mark && (alt and (1 shl it)) != 0) "*" else "" }
    return when {
        alt == 0 -> text
        alt == days -> "$text · every other week"
        else -> "$text · * every other week"
    }
}

fun countdownText(next: Long?, now: Long): String {
    if (next == null) return "No upcoming alarms"
    val mins = ((next - now) + 59_999) / 60_000
    val d = mins / 1440
    val h = (mins % 1440) / 60
    val m = mins % 60
    val parts = buildList {
        if (d > 0) add("$d ${if (d == 1L) "day" else "days"}")
        if (h > 0) add("$h ${if (h == 1L) "hour" else "hours"}")
        if (m > 0) add("$m ${if (m == 1L) "minute" else "minutes"}")
    }
    return if (parts.isEmpty()) "Alarm in less than a minute" else "Alarm in " + parts.joinToString(" ")
}

// ---------------------------------------------------------------- animation helpers

/** Items fade, rise and scale in one after another with a soft spring. */
@Composable
fun Modifier.staggerIn(index: Int): Modifier {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(index.coerceAtMost(8) * 45L)
        a.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessLow))
    }
    return this.graphicsLayer {
        alpha = a.value.coerceIn(0f, 1f)
        translationY = (1f - a.value) * 64f
        val s = 0.95f + 0.05f * a.value
        scaleX = s; scaleY = s
    }
}

@Composable
fun mrSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = Color.White,
    checkedTrackColor = MaterialTheme.colorScheme.primary,
    checkedBorderColor = Color.Transparent,
    uncheckedThumbColor = Color.White,
    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    uncheckedBorderColor = Color.Transparent,
)

/** Big pill button (Samsung Clock bottom buttons): squishes on press, colour cross-fades. */
@Composable
fun PillButton(
    text: String, container: Color, content: Color,
    modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val sc by animateFloatAsState(
        if (pressed) 0.94f else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), label = "pill",
    )
    val bg by animateColorAsState(container.copy(alpha = container.alpha * (if (enabled) 1f else 0.4f)), label = "pillBg")
    Box(
        modifier.height(60.dp).graphicsLayer { scaleX = sc; scaleY = sc }.clip(RoundedCornerShape(30.dp)).background(bg)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress); onClick()
            },
        contentAlignment = Alignment.Center,
    ) { Text(text, color = content, fontWeight = FontWeight.SemiBold, fontSize = 18.sp) }
}

@Composable
fun SelectDot(selected: Boolean) {
    val cs = MaterialTheme.colorScheme
    val bg by animateColorAsState(if (selected) cs.primary else Color.Transparent, label = "dotBg")
    val sc by animateFloatAsState(if (selected) 1f else 0.92f, spring(Spring.DampingRatioMediumBouncy), label = "dotSc")
    Box(
        Modifier.size(26.dp).graphicsLayer { scaleX = sc; scaleY = sc }.clip(CircleShape).background(bg)
            .border(2.dp, if (selected) cs.primary else cs.onSurfaceVariant.copy(alpha = 0.6f), CircleShape),
        contentAlignment = Alignment.Center,
    ) { if (selected) Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
}

/** Large page title like the One UI header. */
@Composable
fun ScreenTitle(title: String, subtitle: @Composable (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 64.dp, bottom = 16.dp)) {
        Text(title, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        if (subtitle != null) { Spacer(Modifier.height(2.dp)); subtitle() }
    }
}

// ---------------------------------------------------------------- wheel picker

/**
 * Snapping wheel (5 rows, centre row selected). With [infinite] = true it loops
 * like Samsung's picker: scrolling past 23 continues at 00 and past 59 at 00.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Wheel(
    count: Int, initial: Int, label: (Int) -> String, onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier, infinite: Boolean = true,
    itemHeight: Dp = 52.dp, rows: Int = 5, fontSize: TextUnit = 38.sp,
) {
    val cs = MaterialTheme.colorScheme
    val itemPx = with(LocalDensity.current) { itemHeight.toPx() }
    val safeInitial = initial.coerceIn(0, count - 1)
    val total = if (infinite) Int.MAX_VALUE else count
    val start = if (infinite) (Int.MAX_VALUE / 2 / count) * count + safeInitial else safeInitial
    val state = rememberLazyListState(initialFirstVisibleItemIndex = start)
    val fling = rememberSnapFlingBehavior(lazyListState = state)
    val haptic = LocalHapticFeedback.current
    val callback by rememberUpdatedState(onSelected)
    val selRaw by remember {
        derivedStateOf {
            (state.firstVisibleItemIndex + if (state.firstVisibleItemScrollOffset > itemPx / 2) 1 else 0)
                .coerceIn(0, total - 1)
        }
    }
    LaunchedEffect(state) {
        launch { snapshotFlow { selRaw }.drop(1).collect { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) } }
        snapshotFlow { state.isScrollInProgress }.filter { !it }.collect { callback(selRaw % count) }
    }
    LazyColumn(
        state = state, flingBehavior = fling,
        modifier = modifier.height(itemHeight * rows),
        contentPadding = PaddingValues(vertical = itemHeight * (rows / 2)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        items(total) { index ->
            val chosen = index == selRaw
            Box(
                Modifier.height(itemHeight).fillMaxWidth().graphicsLayer {
                    // rows fade and shrink the further they are from the centre
                    val info = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
                    val d = if (info == null) 3f else info.offset / itemPx
                    val t = (abs(d) / (rows / 2f + 0.4f)).coerceIn(0f, 1f)
                    alpha = 1f - 0.75f * t
                    val s = 1f - 0.3f * t
                    scaleX = s; scaleY = s
                },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(index % count), fontSize = fontSize,
                    fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium,
                    color = if (chosen) cs.onSurface else cs.onSurfaceVariant,
                )
            }
        }
    }
}

// ---------------------------------------------------------------- analog clock

@Composable
fun AnalogClock(zone: ZoneId, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    var now by remember { mutableStateOf(ZonedDateTime.now(zone)) }
    LaunchedEffect(zone) { while (true) { now = ZonedDateTime.now(zone); delay(40) } }
    val face = cs.surfaceContainer
    val rim = cs.outlineVariant
    val ink = cs.onSurface
    val soft = cs.onSurfaceVariant
    val accent = cs.primary
    Canvas(modifier) {
        val r = size.minDimension / 2f
        val c = center
        drawCircle(face, r)
        drawCircle(rim, r - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
        for (i in 0 until 60) {
            val a = Math.toRadians(i * 6.0 - 90.0)
            val major = i % 5 == 0
            val r1 = r - (if (major) 20.dp else 14.dp).toPx()
            val r2 = r - 10.dp.toPx()
            drawLine(
                if (major) ink else soft.copy(alpha = 0.5f),
                Offset(c.x + (r1 * cos(a)).toFloat(), c.y + (r1 * sin(a)).toFloat()),
                Offset(c.x + (r2 * cos(a)).toFloat(), c.y + (r2 * sin(a)).toFloat()),
                strokeWidth = (if (major) 2.5f else 1.2f).dp.toPx(), cap = StrokeCap.Round,
            )
        }
        val sec = now.second + now.nano / 1_000_000_000.0
        val min = now.minute + sec / 60.0
        val hr = (now.hour % 12) + min / 60.0
        fun hand(deg: Double, len: Float, w: Float, color: Color) {
            val a = Math.toRadians(deg - 90.0)
            drawLine(
                color, c, Offset(c.x + (len * cos(a)).toFloat(), c.y + (len * sin(a)).toFloat()),
                strokeWidth = w, cap = StrokeCap.Round,
            )
        }
        hand(hr * 30.0, r * 0.5f, 5.dp.toPx(), ink)
        hand(min * 6.0, r * 0.74f, 3.5f.dp.toPx(), ink)
        hand(sec * 6.0, r * 0.82f, 1.8f.dp.toPx(), accent)
        drawCircle(accent, 5.dp.toPx(), c)
        drawCircle(face, 2.dp.toPx(), c)
    }
}
