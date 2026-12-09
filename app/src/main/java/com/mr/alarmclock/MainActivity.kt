package com.mr.alarmclock

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import android.widget.Toast
import java.time.LocalDate
import java.time.LocalTime

class MainActivity : ComponentActivity() {
    private var asked = false
    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Notifs.ensureChannels(this)
        AlarmScheduler.rescheduleAll(this)
        setContent { MRTheme { MainApp() } }
    }

    override fun onResume() {
        super.onResume()
        if (!asked) { asked = true; askPermissions() }
    }

    /** One permission prompt per launch, in order of importance. */
    private fun askPermissions() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) { notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS); return }

        if (Build.VERSION.SDK_INT >= 31 && !getSystemService(AlarmManager::class.java).canScheduleExactAlarms()) {
            startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
            return
        }
        if (Build.VERSION.SDK_INT >= 34 && !getSystemService(NotificationManager::class.java).canUseFullScreenIntent()) {
            startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
        }
    }
}

private class EditHolder {
    var alarm: Alarm? = null
    var isNew = true
}

@Composable
fun MainApp() {
    val ctx = LocalContext.current.applicationContext
    val haptic = LocalHapticFeedback.current
    val cs = MaterialTheme.colorScheme
    val alarms = remember { mutableStateListOf<Alarm>().apply { addAll(AlarmStore.load(ctx)) } }
    val stopwatch = remember { StopwatchState() }
    val timer = remember { TimerState(ctx) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var format by remember { mutableIntStateOf(Prefs.timeFormat(ctx)) }
    var resumes by remember { mutableIntStateOf(0) }
    var showSettings by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var addCity by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Alarm?>(null) }
    val holder = remember { EditHolder() }
    var selectMode by remember { mutableStateOf(false) }
    val selected = remember { mutableStateListOf<Int>() }
    val use24 = remember(format, resumes) { resolve24(ctx, format) }
    val setupMessage = remember(resumes) { Health.problem(ctx) }

    // alarms change in the background (one-time alarms switch off, notification "Dismiss"): refresh on return
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        alarms.clear(); alarms.addAll(AlarmStore.load(ctx)); timer.sync(); resumes++
    }

    fun persist(a: Alarm) {
        val i = alarms.indexOfFirst { it.id == a.id }
        if (i >= 0) alarms[i] = a else alarms.add(a)
        alarms.sortWith(compareBy<Alarm>({ it.hour }, { it.minute }))
        AlarmStore.save(ctx, alarms.toList())
        AlarmScheduler.schedule(ctx, a)
    }
    fun delete(ids: List<Int>) {
        ids.forEach { id ->
            alarms.firstOrNull { it.id == id }?.let { Sounds.deleteImported(ctx, it.soundUri) }
            AlarmScheduler.cancel(ctx, id)
        }
        alarms.removeAll { it.id in ids }
        AlarmStore.save(ctx, alarms.toList())
    }
    fun exitSelect() { selectMode = false; selected.clear() }
    fun openEditor(a: Alarm) { holder.isNew = alarms.none { it.id == a.id }; holder.alarm = a; editing = a }
    fun newAlarm(): Alarm {
        val now = LocalTime.now()
        val id = (alarms.maxOfOrNull { it.id } ?: 0) + 1
        return Alarm(id, now.hour, now.minute, anchorDay = weekStart(LocalDate.now()).toEpochDay())
    }

    BackHandler(enabled = selectMode) { exitSelect() }

    val tabs = listOf(
        "Alarm" to Icons.Rounded.Alarm,
        "World Clock" to Icons.Rounded.Public,
        "Stopwatch" to Icons.Rounded.Timer,
        "Timer" to Icons.Rounded.HourglassBottom,
    )

    CompositionLocalProvider(LocalUse24h provides use24) {
        Box(Modifier.fillMaxSize().background(cs.background)) {
            Scaffold(
                containerColor = cs.background,
                bottomBar = {
                    AnimatedContent(
                        targetState = selectMode && tab == 0,
                        transitionSpec = { (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { it } + fadeOut()) },
                        label = "bottomBar",
                    ) { selecting ->
                        if (selecting) {
                            Box(Modifier.fillMaxWidth().background(cs.background).navigationBarsPadding().padding(16.dp)) {
                                PillButton(
                                    if (selected.isEmpty()) "Delete" else "Delete (${selected.size})",
                                    cs.error, Color.White, Modifier.fillMaxWidth(), enabled = selected.isNotEmpty(),
                                ) { delete(selected.toList()); exitSelect() }
                            }
                        } else {
                            NavigationBar(containerColor = cs.background, tonalElevation = 0.dp) {
                                tabs.forEachIndexed { i, (name, icon) ->
                                    NavigationBarItem(
                                        selected = tab == i,
                                        onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); tab = i },
                                        icon = {
                                            val sc by animateFloatAsState(
                                                if (tab == i) 1.2f else 1f,
                                                spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), label = "navIcon",
                                            )
                                            Icon(icon, contentDescription = name, modifier = Modifier.graphicsLayer { scaleX = sc; scaleY = sc })
                                        },
                                        label = { Text(name, fontSize = 11.sp, maxLines = 1) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = cs.primary, selectedTextColor = cs.primary,
                                            unselectedIconColor = cs.onSurfaceVariant, unselectedTextColor = cs.onSurfaceVariant,
                                            indicatorColor = cs.primary.copy(alpha = 0.14f),
                                        ),
                                    )
                                }
                            }
                        }
                    }
                },
            ) { pad ->
                Box(Modifier.padding(pad).fillMaxSize()) {
                    AnimatedContent(
                        targetState = tab,
                        modifier = Modifier.fillMaxSize(),
                        transitionSpec = {
                            val dir = if (targetState > initialState) 1 else -1
                            (slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { it / 5 * dir } + fadeIn(tween(220))) togetherWith
                                (slideOutHorizontally { -it / 5 * dir } + fadeOut(tween(150)))
                        },
                        label = "tabs",
                    ) { t ->
                        when (t) {
                            0 -> AlarmScreen(
                                alarms = alarms, selectMode = selectMode, selected = selected,
                                onOpen = { openEditor(it) },
                                onLongPress = {
                                    if (!selectMode) { selectMode = true; selected.add(it.id) }
                                    else if (it.id !in selected) selected.add(it.id) else selected.remove(it.id)
                                },
                                onToggleSelect = { if (it.id in selected) selected.remove(it.id) else selected.add(it.id) },
                                onEnabled = { a, on -> persist(a.copy(enabled = on, skipUntil = 0L)) },
                                setupMessage = setupMessage,
                                onFixSetup = { Health.fixFirst(ctx) },
                            )
                            1 -> WorldClockScreen(adding = addCity, onAddingChange = { addCity = it })
                            2 -> StopwatchScreen(stopwatch)
                            else -> TimerScreen(timer)
                        }
                    }

                    // ---- top actions (Samsung: "+" and "⋮" at the top right) ----
                    Crossfade(
                        targetState = selectMode && tab == 0,
                        modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
                        label = "topBar",
                    ) { selecting ->
                        if (selecting) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                IconButton({ exitSelect() }) { Icon(Icons.Rounded.Close, "Cancel") }
                                Text(
                                    if (selected.isEmpty()) "Select alarms" else "${selected.size} selected",
                                    fontSize = 18.sp, fontWeight = FontWeight.Bold,
                                )
                                Spacer(Modifier.weight(1f))
                                val all = selected.size == alarms.size
                                TextButton({
                                    if (all) selected.clear() else { selected.clear(); selected.addAll(alarms.map { it.id }) }
                                }) { Text(if (all) "Deselect all" else "Select all", fontWeight = FontWeight.SemiBold) }
                            }
                        } else {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (tab == 0 || tab == 1) IconButton({
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    if (tab == 0) openEditor(newAlarm()) else addCity = true
                                }) { Icon(Icons.Rounded.Add, "Add") }
                                Box {
                                    IconButton({ menuOpen = true }) { Icon(Icons.Rounded.MoreVert, "More options") }
                                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, shape = RoundedCornerShape(20.dp)) {
                                        if (tab == 0 && alarms.isNotEmpty()) DropdownMenuItem(
                                            text = { Text("Delete alarms") },
                                            onClick = { menuOpen = false; selectMode = true },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Settings") },
                                            onClick = { menuOpen = false; showSettings = true },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ---- full-screen alarm editor slides over the app (hides the bottom bar like Samsung) ----
            AnimatedVisibility(
                visible = editing != null,
                enter = slideInVertically(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) { it / 6 } +
                    fadeIn(tween(220)) + scaleIn(spring(stiffness = Spring.StiffnessMediumLow), initialScale = 0.94f),
                exit = slideOutVertically(tween(220)) { it / 6 } + fadeOut(tween(180)) + scaleOut(targetScale = 0.96f),
            ) {
                Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) {
                    holder.alarm?.let { e ->
                        key(e.id) {
                            AlarmEditorScreen(
                                initial = e, isNew = holder.isNew,
                                onSave = { persist(it); editing = null },
                                onDelete = { delete(listOf(e.id)); editing = null },
                                onClose = { editing = null },
                            )
                        }
                    }
                }
            }
        }

        if (showSettings) {
            SettingsSheet(
                format = format, use24 = use24, resumes = resumes,
                onFormat = { format = it; Prefs.setTimeFormat(ctx, it) },
                onDismiss = { showSettings = false },
            )
        }
    }
}

@Composable
private fun HealthRow(title: String, detail: String, ok: Boolean, action: String, onFix: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (ok) Icons.Rounded.Check else Icons.Rounded.Warning, null,
            tint = if (ok) Color(0xFF34C759) else MROrange, modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(if (ok) "On" else detail, fontSize = 13.sp, color = cs.onSurfaceVariant)
        }
        if (!ok) TextButton(onFix) { Text(action, fontWeight = FontWeight.Bold) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(format: Int, use24: Boolean, resumes: Int, onFormat: (Int) -> Unit, onDismiss: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current.applicationContext
    val haptic = LocalHapticFeedback.current
    // re-read the system settings every time the user comes back from the Android settings screens
    val notif = remember(resumes) { Health.notifications(ctx) }
    val full = remember(resumes) { Health.fullScreen(ctx) }
    val overlay = remember(resumes) { Health.overlay(ctx) }
    val exact = remember(resumes) { Health.exactAlarms(ctx) }
    val battery = remember(resumes) { Health.battery(ctx) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = cs.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
            Text("Settings", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(20.dp))
            Text("Alarm reliability", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text("All of these should be on so alarms ring on time and open over the lock screen.", fontSize = 13.sp, color = cs.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            HealthRow("Notifications", "Off. Alarms cannot show on the lock screen", notif, "Allow") { Health.openNotifications(ctx) }
            HealthRow("Full-screen alarm screen", "Off. The alarm will not open when the phone is locked", full, "Allow") { Health.openFullScreen(ctx) }
            HealthRow("Display over other apps", "Off. The alarm screen may not open when the phone is locked or off", overlay, "Allow") { Health.openOverlay(ctx) }
            HealthRow("Exact alarms", "Off. Alarms may ring late", exact, "Allow") { Health.openExact(ctx) }
            if (Health.isXiaomi()) {
                val lock = remember(resumes) { Health.xiaomiLockScreen(ctx) }
                val pop = remember(resumes) { Health.xiaomiBackgroundPopup(ctx) }
                HealthRow(
                    "Xiaomi: Show on lock screen",
                    if (lock == null) "Open the Xiaomi permissions screen and turn it on" else "Off. Needed to show the alarm over the lock screen",
                    lock == true, "Open",
                ) { Health.openXiaomi(ctx) }
                HealthRow(
                    "Xiaomi: Pop-up windows in background",
                    if (pop == null) "Open the Xiaomi permissions screen and turn on \"Display pop-up windows while running in the background\""
                    else "Off. Needed to open the alarm screen from the background",
                    pop == true, "Open",
                ) { Health.openXiaomi(ctx) }
                Text("Also set Autostart to On and the battery saver to No restrictions for this app.", fontSize = 13.sp, color = cs.onSurfaceVariant, modifier = Modifier.padding(vertical = 4.dp))
            }
            HealthRow("Battery: Unrestricted", "Recommended: open Battery and choose Unrestricted", battery, "Open") { Health.openBattery(ctx) }
            Spacer(Modifier.height(8.dp))
            PillButton("Test alarm screen", cs.primary, Color.White, Modifier.fillMaxWidth()) {
                AlarmScheduler.scheduleTest(ctx)
                Toast.makeText(ctx, "Lock your phone now. The alarm rings in 10 seconds.", Toast.LENGTH_LONG).show()
            }
            Text("Rings in 10 seconds so you can lock the phone and check that the alarm screen appears.", fontSize = 13.sp, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))

            val report = remember(resumes) { RingLog.report(ctx) }
            if (report != null) {
                Spacer(Modifier.height(20.dp))
                Text("Last alarm report", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("Shows what your phone allowed the last time an alarm rang.", fontSize = 13.sp, color = cs.onSurfaceVariant)
                Text(report, fontSize = 12.sp, fontFamily = FontFamily.Monospace, lineHeight = 17.sp, modifier = Modifier.padding(top = 8.dp))
            }

            Spacer(Modifier.height(24.dp))
            Text("Time format", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text("Used for alarms, World Clock, notifications and the ring screen.", fontSize = 13.sp, color = cs.onSurfaceVariant)
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("System", "12-hour", "24-hour").forEachIndexed { i, n ->
                    FilterChip(
                        selected = format == i,
                        onClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onFormat(i) },
                        label = { Text(n) },
                    )
                }
            }
            val (main, suffix) = timeParts(15, 30, use24)
            AnimatedContent(
                targetState = if (suffix.isEmpty()) main else "$main $suffix",
                transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut()) },
                label = "example",
            ) { txt ->
                Text("Example: $txt", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = cs.primary, modifier = Modifier.padding(top = 14.dp))
            }

            val version = remember {
                runCatching {
                    val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
                    "${pi.versionName} (${PackageInfoCompat.getLongVersionCode(pi)})"
                }.getOrDefault("")
            }
            Text("MR Alarm and Clock $version", fontSize = 12.sp, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 28.dp))
        }
    }
}
