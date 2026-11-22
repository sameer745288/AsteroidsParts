package dev.sam.asteroidsparts

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.util.Calendar

private val scheduleDays = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
private val scheduleDayNames = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

// Prototype convention: overnight windows belong to the day on which they start.
private fun scheduleActive(now: LocalDateTime, start: Int, end: Int, days: Int): Boolean {
    if (start == end) return false
    val minute = now.hour * 60 + now.minute
    val today = now.dayOfWeek.value - 1
    val previous = (today + 6) % 7
    fun selected(day: Int) = days and (1 shl day) != 0
    return if (start < end) {
        selected(today) && minute >= start && minute < end
    } else {
        (selected(today) && minute >= start) || (selected(previous) && minute < end)
    }
}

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
    // Initial times are prototype defaults, not verified upstream defaults.
    var enabled by rememberSaveable { mutableStateOf(false) }
    var start by rememberSaveable { mutableIntStateOf(22 * 60) }
    var end by rememberSaveable { mutableIntStateOf(7 * 60) }
    var days by rememberSaveable { mutableIntStateOf(127) }
    var editingTime by rememberSaveable { mutableStateOf<String?>(null) }
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(1000)
        }
    }
    val valid = start != end && days != 0
    val active = enabled && valid && scheduleActive(now, start, end, days)
    val status = when {
        !enabled -> "Schedule disabled"
        !valid -> "Schedule incomplete"
        active -> "Schedule active"
        else -> "Schedule inactive"
    }
    val statusSummary = when {
        !enabled -> "Turn on the schedule to set quiet hours."
        start == end -> "Choose different start and end times."
        days == 0 -> "Select at least one active day."
        active -> "Glyph features would be disabled now. Torch stays available."
        else -> "Glyph features are not restricted by the schedule now."
    }
    fun formatTime(minutes: Int): String {
        val calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, minutes / 60)
            set(Calendar.MINUTE, minutes % 60)
            set(Calendar.SECOND, 0)
        }
        return DateFormat.getTimeFormat(context).format(calendar.time)
    }

    BackHandler(onBack = onBack)
    SettingsPage(title = "Schedule Glyph", onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(
                Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp),
                color = if (active) colors.primaryContainer else colors.surfaceContainerHigh,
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
                        drawCircle(if (active) colors.onPrimaryContainer else colors.onSurface,
                            radius = 4.dp.toPx(), center = androidx.compose.ui.geometry.Offset(x(now.hour * 60 + now.minute), y))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("00:00", style = MaterialTheme.typography.labelSmall)
                        Text("12:00", style = MaterialTheme.typography.labelSmall)
                        Text("24:00", style = MaterialTheme.typography.labelSmall)
                    }
                    Text("Status preview · no system schedule applied", style = MaterialTheme.typography.bodySmall)
                }
            }
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(32.dp),
                color = if (enabled) colors.primaryContainer else colors.surfaceContainerHigh,
                contentColor = if (enabled) colors.onPrimaryContainer else colors.onSurface) {
                Row(Modifier.fillMaxWidth().toggleable(enabled, role = Role.Switch) { enabled = it }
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
                Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = colors.surfaceContainerHigh) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(scheduleDaySummary(days), style = MaterialTheme.typography.titleMedium,
                            color = colors.onSurface.copy(alpha = if (enabled) 1f else .38f))
                        // Two rows avoid clipped weekday labels on narrow screens or large font sizes.
                        listOf(0..3, 4..6).forEach { range ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                range.forEach { index ->
                                    FilterChip(
                                        selected = days and (1 shl index) != 0,
                                        onClick = { days = days xor (1 shl index) },
                                        label = { Text(scheduleDays[index], maxLines = 1) },
                                        enabled = enabled,
                                        modifier = Modifier.weight(1f).semantics { contentDescription = scheduleDayNames[index] }
                                    )
                                }
                                if (range.count() == 3) Spacer(Modifier.weight(1f))
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = { days = 127 }, enabled = enabled) { Text("Every day") }
                            TextButton(onClick = { days = 0 }, enabled = enabled) { Text("Clear all") }
                        }
                    }
                }
            }
            Text("During scheduled hours, Glyph features will be disabled except the Glyph torch. The torch tile will remain available.",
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
                if (target == "start") start = minutes else end = minutes
                editingTime = null
            }
        )
    }
}

@Composable
private fun ScheduleTimeRow(title: String, time: String, summary: String, enabled: Boolean, index: Int, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val alpha = if (enabled) 1f else .38f
    Surface(Modifier.fillMaxWidth(), shape = preferenceShape(index, 2), color = colors.surfaceContainerHigh) {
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
    var keyboardMode by rememberSaveable { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(title, Modifier.align(Alignment.Start), style = MaterialTheme.typography.titleMedium)
                if (keyboardMode) TimeInput(state = state) else TimePicker(state = state)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { keyboardMode = !keyboardMode }) { Text(if (keyboardMode) "Clock" else "Keyboard") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    TextButton(onClick = { onConfirm(state.hour * 60 + state.minute) }) { Text("OK") }
                }
            }
        }
    }
}
