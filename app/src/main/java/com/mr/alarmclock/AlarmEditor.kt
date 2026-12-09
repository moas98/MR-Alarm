package com.mr.alarmclock

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.IntentCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** Snooze lengths the − / + buttons step through (minutes). */
private val SNOOZE_STEPS = (1..10).toList() + listOf(15, 20, 25, 30)

/** How many times the alarm may be snoozed. */
private val SNOOZE_COUNTS = listOf(1, 2, 3, 5, 10)

private fun minutesText(m: Int) = if (m == 1) "1 minute" else "$m minutes"
private fun timesText(n: Int) = if (n == 1) "1 time" else "$n times"

@Composable
private fun GroupCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
    ) { Column(Modifier.padding(vertical = 6.dp), content = content) }
}

@Composable
private fun SettingRow(
    title: String, value: String? = null, onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.Medium)
            if (value != null) AnimatedContent(
                targetState = value,
                transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut()) },
                label = "rowValue",
            ) { Text(it, fontSize = 14.sp, color = cs.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        trailing?.invoke()
    }
}

@Composable
private fun RowDivider() = HorizontalDivider(
    modifier = Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
)

@Composable
private fun RadioRow(title: String, subtitle: String?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, fontWeight = FontWeight.SemiBold)
            if (subtitle != null) Text(subtitle, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun StepButton(plus: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier.size(52.dp).alpha(if (enabled) 1f else 0.35f).clip(CircleShape).background(cs.surfaceContainerHigh)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(if (plus) Icons.Rounded.Add else Icons.Rounded.Remove, if (plus) "More minutes" else "Fewer minutes", tint = cs.onSurface) }
}

/** [ - ]  value  [ + ] (Samsung style stepper). */
@Composable
private fun Stepper(
    value: Int, format: (Int) -> String, canMinus: Boolean, canPlus: Boolean,
    onMinus: () -> Unit, onPlus: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        StepButton(plus = false, enabled = canMinus, onClick = onMinus)
        AnimatedContent(
            targetState = value,
            modifier = Modifier.weight(1f),
            transitionSpec = {
                if (targetState > initialState) (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut())
                else (slideInVertically { -it } + fadeIn()) togetherWith (slideOutVertically { it } + fadeOut())
            },
            label = "stepperValue",
        ) { v ->
            Text(format(v), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        StepButton(plus = true, enabled = canPlus, onClick = onPlus)
    }
}

/** Full-screen "Add alarm / Edit alarm" page (Samsung Clock style). */
@Composable
fun AlarmEditorScreen(
    initial: Alarm, isNew: Boolean,
    onSave: (Alarm) -> Unit, onDelete: () -> Unit, onClose: () -> Unit,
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
    var altDays by remember { mutableIntStateOf(initial.altDays and initial.days) }
    var startNext by remember { mutableStateOf(!ringsThisWeek) }
    var label by remember { mutableStateOf(initial.label) }
    var vibrate by remember { mutableStateOf(initial.vibrate) }
    var snoozeOn by remember { mutableStateOf(initial.snoozeMin > 0) }
    var snoozeVal by remember { mutableIntStateOf(if (initial.snoozeMin > 0) initial.snoozeMin else 10) }
    var snoozeTimes by remember { mutableIntStateOf(if (initial.snoozeCount in SNOOZE_COUNTS) initial.snoozeCount else 3) }
    var soundUri by remember { mutableStateOf(initial.soundUri) }
    var soundName by remember { mutableStateOf(initial.soundName) }
    var showSound by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }

    /** Remove a song copy imported during this edit if the user replaces / abandons it. */
    fun releaseImported() { if (soundUri != initial.soundUri) Sounds.deleteImported(ctx, soundUri) }
    val close = { releaseImported(); onClose() }
    BackHandler { close() }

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

    // single tap: select / unselect a day.  double tap: ring that day only every other week (orange)
    fun tapDay(i: Int) {
        val bit = 1 shl i
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if ((days and bit) != 0) { days = days and bit.inv(); altDays = altDays and bit.inv() } else days = days or bit
    }
    fun doubleTapDay(i: Int) {
        val bit = 1 shl i
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if ((days and bit) == 0) { days = days or bit; altDays = altDays or bit } else altDays = altDays xor bit
    }

    fun build() = initial.copy(
        hour = hour, minute = minute, label = label.trim(), days = days,
        altDays = altDays and days,
        anchorDay = (if (startNext) thisWeek.plusWeeks(1) else thisWeek).toEpochDay(),
        enabled = true, vibrate = vibrate, soundUri = soundUri, soundName = soundName,
        snoozeMin = if (snoozeOn) snoozeVal else 0, snoozeCount = snoozeTimes, skipUntil = 0L,
    )

    val nowMs by produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); delay(1000) } }
    val nextMs = build().nextTrigger(ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMs), ZoneId.systemDefault()))
        ?.toInstant()?.toEpochMilli()

    Column(Modifier.fillMaxSize().background(cs.background).statusBarsPadding()) {
        // ---- header: title + live countdown ----
        Column(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (isNew) "Add alarm" else "Edit alarm", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            AnimatedContent(
                targetState = countdownText(nextMs, nowMs),
                transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut()) },
                label = "editorCountdown",
            ) { Text(it, fontSize = 15.sp, color = cs.onSurfaceVariant) }
        }

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            // ---- looping wheel time picker (12-hour or 24-hour) ----
            Box(Modifier.fillMaxWidth().height(260.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(26.dp)).background(cs.surfaceContainerHigh))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    if (use24) {
                        Wheel(24, hour, { it.toString().padStart(2, '0') }, { hour = it }, Modifier.width(100.dp))
                        Text(":", fontSize = 38.sp, fontWeight = FontWeight.Bold)
                        Wheel(60, minute, { it.toString().padStart(2, '0') }, { minute = it }, Modifier.width(100.dp))
                    } else {
                        // like Samsung: AM/PM on the left, then hour : minute
                        Wheel(
                            2, if (hour >= 12) 1 else 0, { if (it == 0) "AM" else "PM" },
                            { hour = hour % 12 + (if (it == 1) 12 else 0) },
                            Modifier.width(68.dp), infinite = false, fontSize = 24.sp,
                        )
                        Wheel(
                            12, if (hour % 12 == 0) 11 else hour % 12 - 1, { "${it + 1}" },
                            { hour = (it + 1) % 12 + (if (hour >= 12) 12 else 0) }, Modifier.width(80.dp),
                        )
                        Text(":", fontSize = 38.sp, fontWeight = FontWeight.Bold)
                        Wheel(60, minute, { it.toString().padStart(2, '0') }, { minute = it }, Modifier.width(80.dp))
                        Spacer(Modifier.width(68.dp))
                    }
                }
            }

            // ---- repeat days (double-tap = every other week) ----
            GroupCard {
                SettingRow("Repeat", daySummary(days, altDays))
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    for (i in 0..6) {
                        val on = (days and (1 shl i)) != 0
                        val alt = (altDays and (1 shl i)) != 0
                        val bg by animateColorAsState(
                            when { !on -> cs.surfaceContainerHigh; alt -> MROrange; else -> cs.primary }, label = "pill",
                        )
                        val sc by animateFloatAsState(
                            if (on) 1.08f else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), label = "pillScale",
                        )
                        Box(
                            Modifier.size(40.dp).graphicsLayer { scaleX = sc; scaleY = sc }.clip(CircleShape).background(bg)
                                .pointerInput(i) { detectTapGestures(onTap = { tapDay(i) }, onDoubleTap = { doubleTapDay(i) }) },
                            contentAlignment = Alignment.Center,
                        ) { Text(dayName(i).take(1), color = if (on) Color.White else cs.onSurface, fontWeight = FontWeight.Bold) }
                    }
                }
                Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(cs.primary))
                    Text("  Every week", fontSize = 13.sp, color = cs.onSurfaceVariant)
                    Spacer(Modifier.width(16.dp))
                    Box(Modifier.size(10.dp).clip(CircleShape).background(MROrange))
                    Text("  Every other week", fontSize = 13.sp, color = cs.onSurfaceVariant)
                }
                RowDivider()
                Column(Modifier.animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))) {
                    SettingRow(
                        "Every other week", "Double-tap a day to make only that day alternate, or switch on for all selected days.",
                        trailing = {
                            Switch(
                                checked = days != 0 && altDays == days, enabled = days != 0, colors = mrSwitchColors(),
                                onCheckedChange = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); altDays = if (it) days else 0 },
                            )
                        },
                    )
                    AnimatedVisibility(altDays != 0) {
                        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp)) {
                            Text("First ringing week", fontSize = 13.sp, color = cs.onSurfaceVariant)
                            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(!startNext, { startNext = false }, { Text("This week") })
                                FilterChip(startNext, { startNext = true }, { Text("Next week") })
                            }
                        }
                    }
                }
            }

            // ---- name, sound, vibration ----
            GroupCard {
                TextField(
                    value = label, onValueChange = { label = it }, singleLine = true,
                    placeholder = { Text("Alarm name") },
                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Medium),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                )
                RowDivider()
                SettingRow(
                    "Alarm sound",
                    if (importing) "Importing song…" else soundName.ifBlank { "Default alarm sound" },
                    onClick = { showSound = true },
                )
                RowDivider()
                SettingRow(
                    "Vibration", if (vibrate) "On" else "Off",
                    onClick = { vibrate = !vibrate; haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                    trailing = { Switch(vibrate, { vibrate = it }, colors = mrSwitchColors()) },
                )
            }

            // ---- snooze (Samsung style): on/off, interval with - / +, repeat count with - / + ----
            GroupCard {
                Column(Modifier.animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))) {
                    SettingRow(
                        "Snooze", if (snoozeOn) "${minutesText(snoozeVal)}, ${timesText(snoozeTimes)}" else "Off",
                        onClick = { snoozeOn = !snoozeOn; haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                        trailing = { Switch(snoozeOn, { snoozeOn = it }, colors = mrSwitchColors()) },
                    )
                    AnimatedVisibility(snoozeOn) {
                        val mi = SNOOZE_STEPS.indexOf(snoozeVal).let { if (it >= 0) it else SNOOZE_STEPS.indexOf(10) }
                        val ci = SNOOZE_COUNTS.indexOf(snoozeTimes).let { if (it >= 0) it else SNOOZE_COUNTS.indexOf(3) }
                        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 16.dp)) {
                            Text("Interval", fontSize = 13.sp, color = cs.onSurfaceVariant)
                            Stepper(
                                value = snoozeVal, format = ::minutesText, canMinus = mi > 0, canPlus = mi < SNOOZE_STEPS.lastIndex,
                                onMinus = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); snoozeVal = SNOOZE_STEPS[mi - 1] },
                                onPlus = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); snoozeVal = SNOOZE_STEPS[mi + 1] },
                            )
                            Spacer(Modifier.height(14.dp))
                            Text("Repeat", fontSize = 13.sp, color = cs.onSurfaceVariant)
                            Stepper(
                                value = snoozeTimes, format = ::timesText, canMinus = ci > 0, canPlus = ci < SNOOZE_COUNTS.lastIndex,
                                onMinus = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); snoozeTimes = SNOOZE_COUNTS[ci - 1] },
                                onPlus = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); snoozeTimes = SNOOZE_COUNTS[ci + 1] },
                            )
                        }
                    }
                }
            }

            if (!isNew) {
                TextButton(
                    onClick = onDelete, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = cs.error),
                ) { Text("Delete alarm", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
            }
            Spacer(Modifier.height(16.dp))
        }

        // ---- bottom Cancel / Save ----
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PillButton("Cancel", cs.surfaceContainerHigh, cs.onSurface, Modifier.weight(1f)) { close() }
            PillButton("Save", cs.primary, Color.White, Modifier.weight(1f), enabled = !importing) {
                if (initial.soundUri != soundUri) Sounds.deleteImported(ctx, initial.soundUri)
                onSave(build())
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
                    RadioRow("Default alarm sound", "Your phone's default alarm tone", soundUri.isBlank()) {
                        releaseImported(); soundUri = ""; soundName = ""; showSound = false
                    }
                    RadioRow("Device sounds", "Ringtones and alarm tones", soundUri.isNotBlank() && !soundUri.startsWith("file:")) {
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
                    RadioRow("Choose a song", "Pick an audio file from your device", soundUri.startsWith("file:")) {
                        showSound = false
                        songLauncher.launch(arrayOf("audio/*"))
                    }
                }
            },
            confirmButton = { TextButton({ showSound = false }) { Text("Cancel") } },
        )
    }
}
