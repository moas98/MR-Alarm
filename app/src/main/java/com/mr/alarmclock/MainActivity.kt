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
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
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

    // one-time alarms switch themselves off in the background: refresh when we come back
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        alarms.clear(); alarms.addAll(AlarmStore.load(ctx))
    }

    val tabs = listOf(
        "Alarm" to Icons.Rounded.Alarm,
        "World Clock" to Icons.Rounded.Public,
        "Stopwatch" to Icons.Rounded.Timer,
        "Timer" to Icons.Rounded.HourglassBottom,
    )
    val cs = MaterialTheme.colorScheme
    Scaffold(
        containerColor = cs.background,
        bottomBar = {
            NavigationBar(containerColor = cs.background, tonalElevation = 0.dp) {
                tabs.forEachIndexed { i, (name, icon) ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); tab = i },
                        icon = { Icon(icon, contentDescription = name) },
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
        AnimatedContent(
            targetState = tab,
            modifier = Modifier.padding(pad).fillMaxSize(),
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
    }
}
