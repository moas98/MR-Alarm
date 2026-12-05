package com.mr.alarmclock

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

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

@Composable
fun AlarmScreen(alarms: SnapshotStateList<Alarm>) {
    val ctx = LocalContext.current.applicationContext
    var editing by remember { mutableStateOf<Alarm?>(null) }
    val nowMs by produceState(System.currentTimeMillis()) {
        while (true) { value = System.currentTimeMillis(); delay(1000) }
    }
    val nowZ = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMs), ZoneId.systemDefault())
    val next = alarms.filter { it.enabled }
        .mapNotNull { it.nextTrigger(nowZ)?.toInstant()?.toEpochMilli() }.minOrNull()

    fun persist(a: Alarm) {
        val i = alarms.indexOfFirst { it.id == a.id }
        if (i >= 0) alarms[i] = a else alarms.add(a)
        alarms.sortWith(compareBy<Alarm>({ it.hour }, { it.minute }))
        AlarmStore.save(ctx, alarms.toList())
        AlarmScheduler.schedule(ctx, a)
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(Modifier.padding(horizontal = 8.dp, vertical = 24.dp)) {
                    Text("Alarm", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(countdownText(next, nowMs), style = MaterialTheme.typography.headlineMedium)
                }
            }
            items(alarms, key = { it.id }) { a ->
                AlarmCard(
                    a, Modifier.animateItem(),
                    onClick = { editing = a },
                    onToggle = { persist(a.copy(enabled = it)) },
                )
            }
        }
        FloatingActionButton(
            onClick = {
                val id = (alarms.maxOfOrNull { it.id } ?: 0) + 1
                editing = Alarm(id, 7, 0, anchorDay = weekStart(LocalDate.now()).toEpochDay())
            },
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = Color.White,
        ) { Icon(Icons.Rounded.Add, contentDescription = "Add alarm") }
    }

    editing?.let { e ->
        AlarmEditor(
            initial = e,
            isNew = alarms.none { it.id == e.id },
            onSave = { persist(it); editing = null },
            onDelete = {
                alarms.removeAll { it.id == e.id }
                AlarmScheduler.cancel(ctx, e.id)
                AlarmStore.save(ctx, alarms.toList())
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
}

@Composable
fun AlarmCard(a: Alarm, modifier: Modifier, onClick: () -> Unit, onToggle: (Boolean) -> Unit) {
    val haptic = LocalHapticFeedback.current
    val alpha by animateFloatAsState(if (a.enabled) 1f else 0.45f, spring(), label = "dim")
    val h12 = if (a.hour % 12 == 0) 12 else a.hour % 12
    val mm = a.minute.toString().padStart(2, '0')
    val subtitle = a.label.ifBlank { "Alarm" } + if (a.everyOtherWeek && a.days != 0) " · Every other week" else ""
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(32.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(Modifier.padding(horizontal = 24.dp, vertical = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).alpha(alpha)) {
                Text(subtitle, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("$h12:$mm", fontSize = 48.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (a.hour < 12) "AM" else "PM", fontSize = 18.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(start = 6.dp, bottom = 9.dp),
                    )
                }
                Spacer(Modifier.height(6.dp))
                if (a.days == 0) {
                    Text("Once", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        "SMTWTFS".forEachIndexed { i, ch ->
                            val on = a.hasDay(i)
                            Text(
                                ch.toString(), fontSize = 15.sp,
                                fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                                color = if (on) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                            )
                        }
                    }
                }
            }
            Switch(
                checked = a.enabled,
                onCheckedChange = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onToggle(it) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmEditor(
    initial: Alarm, isNew: Boolean,
    onSave: (Alarm) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val thisWeek = remember { weekStart(LocalDate.now()) }
    val ringsThisWeek = initial.anchorDay == 0L ||
        Math.floorMod((thisWeek.toEpochDay() - initial.anchorDay) / 7, 2L) == 0L

    var h12 by remember { mutableIntStateOf(if (initial.hour % 12 == 0) 12 else initial.hour % 12) }
    var minute by remember { mutableIntStateOf(initial.minute) }
    var pm by remember { mutableStateOf(initial.hour >= 12) }
    var days by remember { mutableIntStateOf(initial.days) }
    var eow by remember { mutableStateOf(initial.everyOtherWeek) }
    var startNext by remember { mutableStateOf(!ringsThisWeek) }
    var label by remember { mutableStateOf(initial.label) }
    var vibrate by remember { mutableStateOf(initial.vibrate) }

    fun build() = initial.copy(
        hour = (h12 % 12) + if (pm) 12 else 0,
        minute = minute,
        label = label.trim(),
        days = days,
        everyOtherWeek = eow && days != 0,
        anchorDay = (if (startNext) thisWeek.plusWeeks(1) else thisWeek).toEpochDay(),
        enabled = true,
        vibrate = vibrate,
    )

    val preview = build().nextTrigger()?.format(DateTimeFormatter.ofPattern("EEE, d MMM · h:mm a"))

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = cs.surfaceContainerLow,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp),
        ) {
            // --- wheel time picker ---
            Box(Modifier.fillMaxWidth().height(168.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(20.dp)).background(cs.surfaceContainerHigh))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Wheel(12, h12 - 1, { "${it + 1}" }, { h12 = it + 1 }, Modifier.width(88.dp))
                    Text(":", fontSize = 34.sp, fontWeight = FontWeight.Bold)
                    Wheel(60, minute, { it.toString().padStart(2, '0') }, { minute = it }, Modifier.width(88.dp))
                    Spacer(Modifier.width(8.dp))
                    Wheel(2, if (pm) 1 else 0, { if (it == 0) "AM" else "PM" }, { pm = it == 1 }, Modifier.width(76.dp), 22.sp)
                }
            }

            // --- day-of-week pills (optional: none selected = one-time alarm) ---
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                "SMTWTFS".forEachIndexed { i, ch ->
                    val on = (days and (1 shl i)) != 0
                    val bg by animateColorAsState(if (on) cs.primary else cs.surfaceContainerHigh, label = "pill")
                    Box(
                        Modifier.size(42.dp).clip(CircleShape).background(bg).clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            days = days xor (1 shl i)
                        },
                        contentAlignment = Alignment.Center,
                    ) { Text(ch.toString(), color = if (on) Color.White else cs.onSurface, fontWeight = FontWeight.Bold) }
                }
            }
            Text(
                if (days == 0) "No days selected · rings once" else "Repeats on the selected days",
                fontSize = 13.sp, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp, start = 4.dp),
            )

            // --- NEW: alternating-week ("every other week") repeat ---
            Spacer(Modifier.height(16.dp))
            Surface(shape = RoundedCornerShape(24.dp), color = cs.surfaceContainer) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Every other week", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "Ring on the chosen days one week, skip the next week, and keep repeating.",
                                fontSize = 13.sp, color = cs.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = eow && days != 0, enabled = days != 0,
                            onCheckedChange = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); eow = it },
                        )
                    }
                    AnimatedVisibility(eow && days != 0) {
                        Column(Modifier.padding(top = 12.dp)) {
                            Text("First ringing week", fontSize = 13.sp, color = cs.onSurfaceVariant)
                            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(!startNext, { startNext = false }, { Text("This week") })
                                FilterChip(startNext, { startNext = true }, { Text("Next week") })
                            }
                        }
                    }
                }
            }
            if (preview != null) {
                Text(
                    "Next ring · $preview", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = cs.primary,
                    modifier = Modifier.padding(top = 12.dp, start = 4.dp),
                )
            }

            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = label, onValueChange = { label = it }, singleLine = true,
                label = { Text("Alarm name") }, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth(),
            )
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Vibration", Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Switch(vibrate, { vibrate = it })
            }

            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!isNew) TextButton(onDelete, colors = ButtonDefaults.textButtonColors(contentColor = cs.error)) { Text("Delete") }
                Spacer(Modifier.weight(1f))
                TextButton(onDismiss) { Text("Cancel") }
                Spacer(Modifier.width(8.dp))
                Button({ onSave(build()) }, shape = RoundedCornerShape(24.dp)) { Text("Save", fontWeight = FontWeight.Bold) }
            }
        }
    }
}

/** Snapping vertical wheel (3 visible rows, centre row selected) with haptic ticks. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Wheel(
    count: Int, initial: Int, label: (Int) -> String, onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier, fontSize: TextUnit = 34.sp,
) {
    val itemH = 56.dp
    val itemPx = with(LocalDensity.current) { itemH.toPx() }
    val state = rememberLazyListState(initialFirstVisibleItemIndex = initial.coerceIn(0, count - 1))
    val fling = rememberSnapFlingBehavior(lazyListState = state)
    val haptic = LocalHapticFeedback.current
    val callback by rememberUpdatedState(onSelected)
    val sel by remember {
        derivedStateOf {
            (state.firstVisibleItemIndex + if (state.firstVisibleItemScrollOffset > itemPx / 2) 1 else 0)
                .coerceIn(0, count - 1)
        }
    }
    LaunchedEffect(state) {
        launch { snapshotFlow { sel }.drop(1).collect { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) } }
        snapshotFlow { state.isScrollInProgress }.filter { !it }.collect { callback(sel) }
    }
    LazyColumn(
        state = state, flingBehavior = fling,
        modifier = modifier.height(itemH * 3),
        contentPadding = PaddingValues(vertical = itemH),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        items(count) { i ->
            Box(Modifier.height(itemH).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    label(i), fontSize = fontSize,
                    fontWeight = if (i == sel) FontWeight.Bold else FontWeight.Medium,
                    color = if (i == sel) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                )
            }
        }
    }
}
