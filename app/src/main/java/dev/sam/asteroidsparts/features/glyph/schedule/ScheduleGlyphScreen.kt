package dev.sam.asteroidsparts.features.glyph.schedule

import android.text.format.DateFormat
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.sam.asteroidsparts.features.glyph.controller.GlyphController
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import dev.sam.asteroidsparts.ui.theme.settingsDialogBackground
import dev.sam.asteroidsparts.ui.theme.settingsMasterOff
import dev.sam.asteroidsparts.ui.theme.settingsMasterOffContent
import dev.sam.asteroidsparts.ui.theme.settingsMasterOn
import dev.sam.asteroidsparts.ui.theme.settingsMasterOnContent
import dev.sam.asteroidsparts.ui.theme.settingsPreferenceBackground
import dev.sam.asteroidsparts.ui.components.SettingsArrow
import dev.sam.asteroidsparts.ui.components.SettingsGroup
import dev.sam.asteroidsparts.ui.components.SettingsPage
import dev.sam.asteroidsparts.ui.components.preferenceShape

private val scheduleDays = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
private val scheduleDayNames = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

private fun scheduleDaySummary(days: Int): String = when (days) {
    0 -> "No days selected"
    127 -> "Every day"
    31 -> "Weekdays (Mon–Fri)"
    96 -> "Weekends (Sat–Sun)"
    else -> scheduleDays.filterIndexed { index, _ -> days and (1 shl index) != 0 }.joinToString(", ")
}

/** UI prototype only. No alarms, services, system settings or physical LEDs are changed. */
@Composable
fun ScheduleGlyphScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val repository = remember(context) { GlyphSettingsRepository.get(context) }
    val controller = remember(context) { GlyphController.get(context) }
    val state by repository.state.collectAsState()
    val saved = (state as? GlyphSettingsState.Ready)?.settings
    if (saved == null) {
        SettingsPage(title = "Schedule Glyph", onBack = onBack) { Text("Waiting for settings", Modifier.padding(it)) }
        return
    }
    val (enabled, start, end, days) = saved.schedule
    fun change(transform: GlyphSchedule.() -> GlyphSchedule) {
        repository.submit { it.copy(schedule = it.schedule.transform()) }
    }
    var editingTime by rememberSaveable { mutableStateOf<String?>(null) }
    val timing by controller.schedule.collectAsState()
    val active = timing.paused
    val valid = saved.schedule.valid
    val next = timing.next?.let {
        DateTimeFormatter.ofPattern("EEE d MMM, HH:mm z")
            .format(it.atZone(java.time.ZoneId.systemDefault()))
    }
    val status = when {
        !enabled -> "Schedule disabled"
        !valid -> "Schedule incomplete"
        active -> "Glyph lighting paused by schedule"
        else -> "Schedule inactive"
    }
    val statusSummary = when {
        !enabled -> "Turn on the schedule to set quiet hours."
        start == end -> "Choose different start and end times."
        days == 0 -> "Select at least one active day."
        active -> "Next scheduled resume · $next"
        else -> "Next scheduled pause · $next"
    }
    val formatter = DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a")
    fun formatTime(minutes: Int) = LocalTime.of(minutes / 60, minutes % 60).format(formatter)

    SettingsPage(title = "Schedule Glyph", onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(
                Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp),
                color = if (active) colors.primaryContainer else colors.settingsPreferenceBackground,
                contentColor = if (active) colors.onPrimaryContainer else colors.onSurface
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Current status", style = MaterialTheme.typography.labelLarge)
                    Text(status, style = MaterialTheme.typography.headlineSmall)
                    Text(statusSummary, style = MaterialTheme.typography.bodyMedium)
                    val track = if (active) colors.onPrimaryContainer.copy(alpha = .20f) else colors.outlineVariant
                    val fill = if (enabled && valid) {
                        if (active) colors.onPrimaryContainer else colors.primary
                    } else colors.onSurfaceVariant.copy(alpha = .38f)
                    Canvas(Modifier.fillMaxWidth().height(20.dp).semantics {
                        contentDescription = "Quiet hours from ${formatTime(start)} to ${formatTime(end)}"
                    }) {
                        val margin = 5.dp.toPx()
                        val w = (size.width - 2 * margin).coerceAtLeast(0f)
                        val y = size.height / 2
                        fun x(m: Int) = margin + w * m / 1440f
                        drawLine(track, androidx.compose.ui.geometry.Offset(x(0), y),
                            androidx.compose.ui.geometry.Offset(x(1440), y), 8.dp.toPx(), StrokeCap.Round)
                        fun interval(a: Int, b: Int) {
                            if (a < b) drawLine(fill, androidx.compose.ui.geometry.Offset(x(a), y),
                                androidx.compose.ui.geometry.Offset(x(b), y), 8.dp.toPx(), StrokeCap.Round)
                        }
                        if (start < end) interval(start, end)
                        else if (start > end) { interval(start, 1440); interval(0, end) }
                        val now = LocalTime.now()
                        drawCircle(if (active) colors.onPrimaryContainer else colors.onSurface,
                            radius = 4.dp.toPx(), center = androidx.compose.ui.geometry.Offset(x(now.hour * 60 + now.minute), y))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("00:00", style = MaterialTheme.typography.labelSmall)
                        Text("12:00", style = MaterialTheme.typography.labelSmall)
                        Text("24:00", style = MaterialTheme.typography.labelSmall)
                    }
                    Text(if (saved.enabled) "Glyph master switch on" else "Glyph master switch off", style = MaterialTheme.typography.bodySmall)
                }
            }
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(32.dp),
                color = if (enabled) colors.settingsMasterOn else colors.settingsMasterOff,
                contentColor = if (enabled) colors.settingsMasterOnContent else colors.settingsMasterOffContent) {
                Row(Modifier.fillMaxWidth().toggleable(enabled, role = Role.Switch) { value -> change { copy(enabled = value) } }
                    .heightIn(min = 72.dp).padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Enable schedule", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Switch(checked = enabled, onCheckedChange = null, thumbContent = { Text(if (enabled) "✓" else "×") })
                }
            }
            SettingsGroup(title = "Quiet hours") {
                ScheduleTimeRow("Start time", formatTime(start), "Glyph features are disabled", enabled, 0) { editingTime = "start" }
                ScheduleTimeRow("End time", formatTime(end), "Glyph features are re-enabled", enabled, 1) { editingTime = "end" }
            }
            if (start > end) Text("Ends the following day", Modifier.padding(horizontal = 12.dp),
                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            if (start == end) Text("Start and end times must differ for this preview.", Modifier.padding(horizontal = 12.dp),
                color = colors.error, style = MaterialTheme.typography.bodySmall)
            SettingsGroup(title = "Active days") {
                Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = colors.settingsPreferenceBackground) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(scheduleDaySummary(days), style = MaterialTheme.typography.titleMedium,
                            color = colors.onSurface.copy(alpha = if (enabled) 1f else .38f))
                        // Keep independent multi-select days in two expressive rows.
                        listOf(0..3, 4..6).forEach { range ->
                            ExpressiveScheduleDayRow(
                                range = range,
                                days = days,
                                enabled = enabled,
                                onDayClick = { index -> change { copy(days = days xor (1 shl index)) } }
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = { change { copy(days = 127) } }, enabled = enabled) { Text("Every day") }
                            TextButton(onClick = { change { copy(days = 0) } }, enabled = enabled) { Text("Clear all") }
                        }
                    }
                }
            }
            Text("Quiet hours pause Glyph lighting, including calls. Overnight hours belong to the starting day.",
                Modifier.padding(horizontal = 12.dp), color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall)
        }
    }
    editingTime?.let { target ->
        ScheduleTimeDialog(
            title = if (target == "start") "Start time" else "End time",
            initialMinutes = if (target == "start") start else end,
            onDismiss = { editingTime = null },
            onConfirm = { minutes ->
                change { if (target == "start") copy(start = minutes) else copy(end = minutes) }
                editingTime = null
            }
        )
    }
}

/** Independent toggles with coordinated Material-style shape and width motion. */
@Composable
private fun ExpressiveScheduleDayRow(
    range: IntRange,
    days: Int,
    enabled: Boolean,
    onDayClick: (Int) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val indices = range.toList()
    val sources = remember(range) { List(indices.size) { MutableInteractionSource() } }
    val pressed = sources.map { source -> source.collectIsPressedAsState().value && enabled }

    // A click gets a complete motion pulse even if the finger is released
    // before the press animation reaches its target (e.g. inside a scrollable Column).
    val pulses = remember(range) { List(indices.size) { Animatable(0f) } }
    val clickCounts = remember(range) { mutableStateListOf<Int>().apply {
        repeat(indices.size) { add(0) }
    } }
    val handledClicks = remember(range) { IntArray(indices.size) }
    indices.forEachIndexed { position, _ ->
        LaunchedEffect(enabled, pressed[position], clickCounts[position]) {
            val pulse = pulses[position]
            if (!enabled) {
                handledClicks[position] = clickCounts[position]
                pulse.snapTo(0f)
            } else if (pressed[position]) {
                pulse.animateTo(1f, spring(dampingRatio = .82f, stiffness = 1000f))
            } else {
                val clicked = handledClicks[position] != clickCounts[position]
                if (clicked) {
                    handledClicks[position] = clickCounts[position]
                    // Finish the expansion even on a very quick tap, then rebound.
                    if (pulse.value < .95f) {
                        pulse.animateTo(1f, tween(durationMillis = 75))
                    }
                }
                pulse.animateTo(0f, spring(dampingRatio = .72f, stiffness = 520f))
            }
        }
    }

    // Redistribute one animation value to the neighboring buttons rather than
    // animating each width independently. A negative spring overshoot produces
    // the rebound: neighbors briefly expand before settling at equal widths.
    val targets = FloatArray(indices.size) { 1f }
    pulses.forEachIndexed { position, pulse ->
        val delta = .18f * pulse.value.coerceIn(-.12f, 1.05f)
        val neighbors = listOf(position - 1, position + 1).filter { it in indices.indices }
        if (neighbors.isNotEmpty()) {
            targets[position] += delta
            neighbors.forEach { neighbor -> targets[neighbor] -= delta / neighbors.size }
        }
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        indices.forEachIndexed { position, index ->
            val checked = days and (1 shl index) != 0
            val radius by animateDpAsState(
                targetValue = when {
                    pressed[position] -> 8.dp
                    checked -> 10.dp
                    else -> 24.dp
                },
                animationSpec = spring(dampingRatio = .78f, stiffness = 650f),
                label = "dayShape"
            )
            val container by animateColorAsState(
                targetValue = when {
                    !enabled && checked -> colors.onSurface.copy(alpha = .12f)
                    !enabled -> colors.onSurface.copy(alpha = .05f)
                    checked -> colors.primary
                    else -> colors.secondaryContainer
                }, label = "dayContainer"
            )
            val content by animateColorAsState(
                targetValue = when {
                    !enabled -> colors.onSurface.copy(alpha = .38f)
                    checked -> colors.onPrimary
                    else -> colors.onSecondaryContainer
                }, label = "dayContent"
            )
            Surface(
                checked = checked,
                onCheckedChange = {
                    clickCounts[position] = clickCounts[position] + 1
                    onDayClick(index)
                },
                enabled = enabled,
                modifier = Modifier.weight(targets[position].coerceAtLeast(.35f))
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = scheduleDayNames[index] },
                shape = RoundedCornerShape(radius.coerceAtLeast(0.dp)),
                color = container,
                contentColor = content,
                interactionSource = sources[position]
            ) {
                Box(Modifier.padding(horizontal = 4.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center) {
                    Text(scheduleDays[index], style = MaterialTheme.typography.labelLarge,
                        maxLines = 1)
                }
            }
        }
        // Keep Friday–Sunday aligned with the first three positions above.
        if (indices.size == 3) Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun ScheduleTimeRow(title: String, time: String, summary: String, enabled: Boolean, index: Int, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val alpha = if (enabled) 1f else .38f
    Surface(Modifier.fillMaxWidth(), shape = preferenceShape(index, 2), color = colors.settingsPreferenceBackground) {
        Row(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 76.dp).padding(16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = colors.onSurface.copy(alpha = alpha))
                Text(summary, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant.copy(alpha = alpha))
            }
            Text(time, style = MaterialTheme.typography.titleMedium, color = colors.primary.copy(alpha = alpha))
            CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant.copy(alpha = alpha)) { SettingsArrow() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScheduleTimeDialog(title: String, initialMinutes: Int, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    val context = LocalContext.current
    val state = rememberTimePickerState(initialHour = initialMinutes / 60,
        initialMinute = initialMinutes % 60, is24Hour = DateFormat.is24HourFormat(context))
    // The clock needs height; short windows (landscape) only get the keyboard fields.
    val tall = LocalConfiguration.current.screenHeightDp.dp > TimePickerDialogDefaults.MinHeightForTimePicker
    var mode by rememberSaveable(stateSaver = Saver<TimePickerDisplayMode, Boolean>(
        save = { it == TimePickerDisplayMode.Picker },
        restore = { if (it) TimePickerDisplayMode.Picker else TimePickerDisplayMode.Input })) {
        mutableStateOf(TimePickerDisplayMode.Picker)
    }
    TimePickerDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.settingsDialogBackground,
        title = {
            Text(title, Modifier.padding(bottom = 20.dp), style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        modeToggleButton = {
            if (tall) TimePickerDialogDefaults.DisplayModeToggle(displayMode = mode, onDisplayModeChange = {
                mode = if (mode == TimePickerDisplayMode.Picker) TimePickerDisplayMode.Input
                    else TimePickerDisplayMode.Picker
            })
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = { Button(onClick = { onConfirm(state.hour * 60 + state.minute) }) { Text("Save") } }
    ) {
        if (tall && mode == TimePickerDisplayMode.Picker) TimePicker(state = state) else TimeInput(state = state)
    }
}
