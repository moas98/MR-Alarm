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
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

class MainActivity : ComponentActivity() {
    private var asked = false
    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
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

@Composable
fun MainApp() {
    val ctx = LocalContext.current.applicationContext
    val haptic = LocalHapticFeedback.current
    val alarms = remember { mutableStateListOf<Alarm>().apply { addAll(AlarmStore.load(ctx)) } }
    val stopwatch = remember { StopwatchState() }
    val timer = remember { TimerState(ctx) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var format by remember { mutableIntStateOf(Prefs.timeFormat(ctx)) }
    var resumes by remember { mutableIntStateOf(0) }
    var showSettings by remember { mutableStateOf(false) }
    val use24 = remember(format, resumes) { resolve24(ctx, format) }

    // one-time alarms switch themselves off in the background: refresh when we come back
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        alarms.clear(); alarms.addAll(AlarmStore.load(ctx)); resumes++
    }

    val tabs = listOf(
        "Alarm" to Icons.Rounded.Alarm,
        "World Clock" to Icons.Rounded.Public,
        "Stopwatch" to Icons.Rounded.Timer,
        "Timer" to Icons.Rounded.HourglassBottom,
    )
    val cs = MaterialTheme.colorScheme
    CompositionLocalProvider(LocalUse24h provides use24) {
        Scaffold(
            containerColor = cs.background,
            bottomBar = {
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
                                indicatorColor = cs.surfaceContainerHigh,
                            ),
                        )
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
                        (slideInHorizontally { it / 6 * dir } + fadeIn()) togetherWith
                            (slideOutHorizontally { -it / 6 * dir } + fadeOut())
                    },
                    label = "tabs",
                ) { t ->
                    when (t) {
                        0 -> AlarmScreen(alarms)
                        1 -> WorldClockScreen()
                        2 -> StopwatchScreen(stopwatch)
                        else -> TimerScreen(timer)
                    }
                }
                IconButton(
                    onClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); showSettings = true },
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 8.dp),
                ) { Icon(Icons.Rounded.Settings, contentDescription = "Settings", tint = cs.onSurfaceVariant) }
            }
        }

        if (showSettings) {
            SettingsSheet(
                format = format, use24 = use24,
                onFormat = { format = it; Prefs.setTimeFormat(ctx, it) },
                onDismiss = { showSettings = false },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(format: Int, use24: Boolean, onFormat: (Int) -> Unit, onDismiss: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = cs.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
            Text("Settings", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(20.dp))
            Text("Time format", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text("Used for alarms, World Clock and the ring screen.", fontSize = 13.sp, color = cs.onSurfaceVariant)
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
        }
    }
}
