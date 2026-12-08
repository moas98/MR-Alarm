package com.mr.alarmclock

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

private fun onceLabel(a: Alarm): String {
    val n = a.nextTrigger() ?: return "Once"
    val today = LocalDate.now()
    val d = n.toLocalDate()
    val prefix = when (d) { today -> "Today"; today.plusDays(1) -> "Tomorrow"; else -> "" }
    val fmt = d.format(DateTimeFormatter.ofPattern("EEE, d MMM"))
    return if (prefix.isEmpty()) fmt else "$prefix, $fmt"
}

@Composable
fun AlarmScreen(
    alarms: List<Alarm>,
    selectMode: Boolean,
    selected: List<Int>,
    onOpen: (Alarm) -> Unit,
    onLongPress: (Alarm) -> Unit,
    onToggleSelect: (Alarm) -> Unit,
    onEnabled: (Alarm, Boolean) -> Unit,
    setupMessage: String?,
    onFixSetup: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val nowMs by produceState(System.currentTimeMillis()) {
        while (true) { value = System.currentTimeMillis(); delay(1000) }
    }
    val nowZ = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMs), ZoneId.systemDefault())
    val next = alarms.filter { it.enabled }
        .mapNotNull { it.nextTrigger(nowZ)?.toInstant()?.toEpochMilli() }.minOrNull()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScreenTitle("Alarm") {
                AnimatedContent(
                    targetState = if (selectMode) "Select the alarms to delete" else countdownText(next, nowMs),
                    transitionSpec = {
                        (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut())
                    },
                    label = "countdown",
                ) { txt -> Text(txt, fontSize = 16.sp, color = cs.onSurfaceVariant) }
            }
        }
        if (setupMessage != null && !selectMode) {
            item {
                SetupBanner(setupMessage, onFixSetup, Modifier.padding(horizontal = 16.dp).staggerIn(0))
            }
        }
        if (alarms.isEmpty()) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(top = 72.dp).staggerIn(0),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("No alarms", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Text("Tap + to add one", color = cs.onSurfaceVariant, textAlign = TextAlign.Center)
                }
            }
        }
        itemsIndexed(alarms, key = { _, a -> a.id }) { i, a ->
            AlarmCard(
                a = a, selectMode = selectMode, selected = a.id in selected,
                modifier = Modifier.animateItem().staggerIn(i).padding(horizontal = 16.dp),
                onClick = { if (selectMode) onToggleSelect(a) else onOpen(a) },
                onLongClick = { onLongPress(a) },
                onToggle = { onEnabled(a, it) },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlarmCard(
    a: Alarm, selectMode: Boolean, selected: Boolean, modifier: Modifier,
    onClick: () -> Unit, onLongClick: () -> Unit, onToggle: (Boolean) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val use24 = LocalUse24h.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(
        if (pressed) 0.97f else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), label = "press",
    )
    val dim by animateFloatAsState(if (a.enabled) 1f else 0.5f, spring(), label = "dim")
    val bg by animateColorAsState(if (selected) cs.primary.copy(alpha = 0.14f) else cs.surfaceContainer, label = "cardBg")
    val (timeText, suffix) = timeParts(a.hour, a.minute, use24)
    val subtitle = a.label.ifBlank { "Alarm" } + when {
        a.days == 0 || a.altDays == 0 -> ""
        a.altDays == a.days -> " · Every other week"
        else -> " · Alternating days"
    }

    Row(
        modifier.fillMaxWidth().graphicsLayer { scaleX = press; scaleY = press }
            .clip(RoundedCornerShape(32.dp)).background(bg)
            .combinedClickable(
                interactionSource = interaction, indication = null,
                onClick = onClick,
                onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onLongClick() },
            )
            .padding(start = 24.dp, end = 20.dp, top = 18.dp, bottom = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedVisibility(selectMode, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) {
            Row { SelectDot(selected); Spacer(Modifier.width(16.dp)) }
        }
        Column(Modifier.weight(1f).alpha(dim)) {
            Text(subtitle, fontSize = 14.sp, color = cs.onSurfaceVariant, maxLines = 1)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(timeText, fontSize = 46.sp, fontWeight = FontWeight.SemiBold)
                if (suffix.isNotEmpty()) Text(
                    suffix, fontSize = 18.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(start = 6.dp, bottom = 8.dp),
                )
            }
            Spacer(Modifier.height(4.dp))
            if (a.days == 0) {
                Text(onceLabel(a), fontSize = 14.sp, color = cs.onSurfaceVariant)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (i in 0..6) {
                        val on = a.hasDay(i)
                        val alt = (a.altDays and (1 shl i)) != 0
                        val col by animateColorAsState(
                            if (on) (if (alt) MROrange else cs.primary) else cs.onSurfaceVariant.copy(alpha = 0.5f), label = "day",
                        )
                        Text(dayName(i).take(1), fontSize = 15.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, color = col)
                    }
                }
            }
        }
        AnimatedVisibility(!selectMode, enter = fadeIn(), exit = fadeOut()) {
            Switch(
                checked = a.enabled,
                onCheckedChange = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onToggle(it) },
                colors = mrSwitchColors(),
            )
        }
    }
}

/** Shown on top of the alarm list while a setting can stop alarms from opening or ringing. */
@Composable
fun SetupBanner(message: String, onFix: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MROrange.copy(alpha = 0.16f))
            .padding(start = 20.dp, top = 12.dp, bottom = 12.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Warning, null, tint = MROrange)
        Spacer(Modifier.width(12.dp))
        Text(message, Modifier.weight(1f), fontSize = 14.sp)
        TextButton(onFix) { Text("Fix", fontWeight = FontWeight.Bold, color = MROrange) }
    }
}
