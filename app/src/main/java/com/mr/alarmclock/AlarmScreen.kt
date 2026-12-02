package com.mr.alarmclock

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.IntentCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

/** Cards fade, rise and scale in one after another with a soft spring. */
@Composable
fun Modifier.staggerIn(index: Int): Modifier {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(index.coerceAtMost(8) * 50L)
        a.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessLow))
    }
    return this.graphicsLayer {
        alpha = a.value.coerceIn(0f, 1f)
        translationY = (1f - a.value) * 70f
        val s = 0.94f + 0.06f * a.value
        scaleX = s; scaleY = s
    }
}

/** Floating "+" button that pops in with a bouncy spring and squishes when pressed. */
@Composable
fun BoxScope.PopFab(onClick: () -> Unit, contentDescription: String) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(250); shown = true }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.88f else 1f, spring(Spring.DampingRatioMediumBouncy), label = "fab")
    AnimatedVisibility(
        visible = shown,
        modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
        enter = scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)) + fadeIn(),
    ) {
        FloatingActionButton(
            onClick = onClick,
            modifier = Modifier.graphicsLayer { scaleX = s; scaleY = s },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = Color.White,
            interactionSource = interaction,
        ) { Icon(Icons.Rounded.Add, contentDescription = contentDescription) }
    }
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
                    AnimatedContent(
                        targetState = countdownText(next, nowMs),
                        transitionSpec = {
                            (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut())
                        },
                        label = "countdown",
                    ) { txt -> Text(txt, style = MaterialTheme.typography.headlineMedium) }
                }
            }
            if (alarms.isEmpty()) {
                item {
                    Text(
                        "Tap + to add your first alarm", color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(top = 48.dp).staggerIn(0),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
            itemsIndexed(alarms, key = { _, a -> a.id }) { i, a ->
                AlarmCard(
                    a, Modifier.animateItem().staggerIn(i),
                    onClick = { editing = a },
                    onToggle = { persist(a.copy(enabled = it)) },
                )
            }
        }
        PopFab(
            onClick = {
                val id = (alarms.maxOfOrNull { it.id } ?: 0) + 1
                editing = Alarm(id, 7, 0, anchorDay = weekStart(LocalDate.now()).toEpochDay())
            },
            contentDescription = "Add alarm",
        )
    }

    editing?.let { e ->
        AlarmEditor(
            initial = e,
            isNew = alarms.none { it.id == e.id },
            onSave = { persist(it); editing = null },
            onDelete = {
                alarms.removeAll { it.id == e.id }
                AlarmScheduler.cancel(ctx, e.id)
                Sounds.deleteImported(ctx, e.soundUri)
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
    val use24 = LocalUse24h.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(
        if (pressed) 0.97f else 1f,
        spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), label = "press",
    )
    val dim by animateFloatAsState(if (a.enabled) 1f else 0.45f, spring(), label = "dim")
    val (timeText, suffix) = timeParts(a.hour, a.minute, use24)
    val subtitle = a.label.ifBlank { "Alarm" } + if (a.everyOtherWeek && a.days != 0) " · Every other week" else ""
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().graphicsLayer { scaleX = press; scaleY = press },
        shape = RoundedCornerShape(32.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        interactionSource = interaction,
    ) {
        Row(Modifier.padding(horizontal = 24.dp, vertical = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).alpha(dim)) {
                Text(subtitle, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(timeText, fontSize = 48.sp, fontWeight = FontWeight.Bold)
                    if (suffix.isNotEmpty()) Text(
                        suffix, fontSize = 18.sp, fontWeight = FontWeight.Medium,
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
                            val col by animateColorAsState(
                                if (on) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                label = "day",
                            )
                            Text(ch.toString(), fontSize = 15.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, color = col)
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

@Composable
private fun SoundOption(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(subtitle, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    val ctx = LocalContext.current.applicationContext
    val haptic = LocalHapticFeedback.current
    val use24 = LocalUse24h.current
    val scope = rememberCoroutineScope()
    val thisWeek = remember { weekStart(LocalDate.now()) }
    val ringsThisWeek = initial.anchorDay == 0L ||
        Math.floorMod((thisWeek.toEpochDay() - initial.anchorDay) / 7, 2L) == 0L

    var hour by remember { mutableIntStateOf(initial.hour) }          // always 0-23
    var minute by remember { mutableIntStateOf(initial.minute) }
    var days by remember { mutableIntStateOf(initial.days) }
    var eow by remember { mutableStateOf(initial.everyOtherWeek) }
    var startNext by remember { mutableStateOf(!ringsThisWeek) }
    var label by remember { mutableStateOf(initial.label) }
    var vibrate by remember { mutableStateOf(initial.vibrate) }
    var soundUri by remember { mutableStateOf(initial.soundUri) }
    var soundName by remember { mutableStateOf(initial.soundName) }
    var showSound by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }

    /** Remove a song copy imported during this edit if the user replaces / abandons it. */
    fun releaseImported() { if (soundUri != initial.soundUri) Sounds.deleteImported(ctx, soundUri) }

    val ringtoneLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            val uri = r.data?.let { IntentCompat.getParcelableExtra(it, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java) }
            releaseImported()
            if (uri == null || uri == Settings.System.DEFAULT_ALARM_ALERT_URI) {
                soundUri = ""; soundName = ""
            } else {
                soundUri = uri.toString(); soundName = Sounds.ringtoneTitle(ctx, uri) ?: "Ringtone"
            }
        }
    }
    val songLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            importing = true
            val res = withContext(Dispatchers.IO) { Sounds.importSong(ctx, uri) }
            importing = false
            if (res != null) { releaseImported(); soundUri = res.first; soundName = res.second }
        }
    }

    fun build() = initial.copy(
        hour = hour, minute = minute, label = label.trim(), days = days,
        everyOtherWeek = eow && days != 0,
        anchorDay = (if (startNext) thisWeek.plusWeeks(1) else thisWeek).toEpochDay(),
        enabled = true, vibrate = vibrate, soundUri = soundUri, soundName = soundName,
    )

    val preview = build().nextTrigger()
        ?.format(DateTimeFormatter.ofPattern(if (use24) "EEE, d MMM · HH:mm" else "EEE, d MMM · h:mm a"))
    val dismiss = { releaseImported(); onDismiss() }

    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = cs.surfaceContainerLow,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp),
        ) {
            // --- wheel time picker (12-hour or 24-hour, from Settings) ---
            Box(Modifier.fillMaxWidth().height(168.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(20.dp)).background(cs.surfaceContainerHigh))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    if (use24) {
                        Wheel(24, hour, { it.toString().padStart(2, '0') }, { hour = it }, Modifier.width(96.dp))
                        Text(":", fontSize = 34.sp, fontWeight = FontWeight.Bold)
                        Wheel(60, minute, { it.toString().padStart(2, '0') }, { minute = it }, Modifier.width(96.dp))
                    } else {
                        Wheel(
                            12, if (hour % 12 == 0) 11 else hour % 12 - 1, { "${it + 1}" },
                            { hour = (it + 1) % 12 + (if (hour >= 12) 12 else 0) }, Modifier.width(88.dp),
                        )
                        Text(":", fontSize = 34.sp, fontWeight = FontWeight.Bold)
                        Wheel(60, minute, { it.toString().padStart(2, '0') }, { minute = it }, Modifier.width(88.dp))
                        Spacer(Modifier.width(8.dp))
                        Wheel(
                            2, if (hour >= 12) 1 else 0, { if (it == 0) "AM" else "PM" },
                            { hour = hour % 12 + (if (it == 1) 12 else 0) }, Modifier.width(76.dp), 22.sp,
                        )
                    }
                }
            }

            // --- day-of-week pills (optional: none selected = one-time alarm) ---
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                "SMTWTFS".forEachIndexed { i, ch ->
                    val on = (days and (1 shl i)) != 0
                    val bg by animateColorAsState(if (on) cs.primary else cs.surfaceContainerHigh, label = "pill")
                    val sc by animateFloatAsState(
                        if (on) 1.08f else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), label = "pillScale",
                    )
                    Box(
                        Modifier.size(42.dp).graphicsLayer { scaleX = sc; scaleY = sc }.clip(CircleShape).background(bg).clickable {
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

            // --- alternating-week ("every other week") repeat ---
            Spacer(Modifier.height(16.dp))
            Surface(shape = RoundedCornerShape(24.dp), color = cs.surfaceContainer) {
                Column(Modifier.padding(16.dp).animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))) {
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
                AnimatedContent(
                    targetState = preview,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "preview",
                ) { txt ->
                    Text(
                        "Next ring · $txt", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = cs.primary,
                        modifier = Modifier.padding(top = 12.dp, start = 4.dp),
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = label, onValueChange = { label = it }, singleLine = true,
                label = { Text("Alarm name") }, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth(),
            )

            // --- alarm sound: device default, device ringtone, or a song from the phone ---
            Surface(
                onClick = { showSound = true },
                shape = RoundedCornerShape(24.dp), color = cs.surfaceContainer,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            ) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).clip(CircleShape).background(cs.primary.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.MusicNote, null, tint = cs.primary)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Alarm sound", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        AnimatedContent(
                            targetState = if (importing) "Importing song…" else soundName.ifBlank { "Default alarm sound" },
                            transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut()) },
                            label = "soundName",
                        ) { txt -> Text(txt, fontSize = 13.sp, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = cs.onSurfaceVariant)
                }
            }

            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Vibration", Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Switch(vibrate, { vibrate = it })
            }

            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!isNew) TextButton(onDelete, colors = ButtonDefaults.textButtonColors(contentColor = cs.error)) { Text("Delete") }
                Spacer(Modifier.weight(1f))
                TextButton(dismiss) { Text("Cancel") }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        if (initial.soundUri != soundUri) Sounds.deleteImported(ctx, initial.soundUri)
                        onSave(build())
                    },
                    enabled = !importing,
                    shape = RoundedCornerShape(24.dp),
                ) { Text("Save", fontWeight = FontWeight.Bold) }
            }
        }
    }

    if (showSound) {
        AlertDialog(
            onDismissRequest = { showSound = false },
            shape = RoundedCornerShape(28.dp),
            title = { Text("Alarm sound") },
            text = {
                Column {
                    SoundOption("Default alarm sound", "Your phone's default alarm tone", soundUri.isBlank()) {
                        releaseImported(); soundUri = ""; soundName = ""; showSound = false
                    }
                    SoundOption("Device sounds", "Ringtones and alarm tones on your phone", soundUri.isNotBlank() && !soundUri.startsWith("file:")) {
                        showSound = false
                        val existing: Uri? = if (soundUri.isBlank() || soundUri.startsWith("file:")) null else Uri.parse(soundUri)
                        ringtoneLauncher.launch(
                            Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                                putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                                putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Alarm sound")
                                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existing)
                            }
                        )
                    }
                    SoundOption("Choose a song", "Pick an audio file from your device", soundUri.startsWith("file:")) {
                        showSound = false
                        songLauncher.launch(arrayOf("audio/*"))
                    }
                }
            },
            confirmButton = { TextButton({ showSound = false }) { Text("Cancel") } },
        )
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
            val chosen = i == sel
            val scale by animateFloatAsState(if (chosen) 1f else 0.82f, spring(stiffness = Spring.StiffnessMedium), label = "wheelScale")
            Box(Modifier.height(itemH).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    label(i), fontSize = fontSize,
                    modifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale },
                    fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium,
                    color = if (chosen) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                )
            }
        }
    }
}
