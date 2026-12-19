package dev.sam.asteroidsparts.features.assist.tour

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.sam.asteroidsparts.R
import dev.sam.asteroidsparts.features.actions.ActionSpec
import dev.sam.asteroidsparts.features.actions.apps.LauncherAppCatalog
import dev.sam.asteroidsparts.features.actions.apps.LauncherAppCatalogState
import dev.sam.asteroidsparts.features.assist.AssistGesture
import dev.sam.asteroidsparts.features.assist.AssistKeyArt
import dev.sam.asteroidsparts.features.assist.AssistKeyArtwork
import dev.sam.asteroidsparts.features.assist.AssistPressMotion
import dev.sam.asteroidsparts.features.assist.assistActionPainter
import dev.sam.asteroidsparts.features.assist.rememberLauncherIcon
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The app's own key artwork with a touch target on the drawn key. [key] decides what a touch does. */
@Composable
internal fun AssistTourPreview(
    icon: Painter,
    fullColorIcon: Boolean,
    description: String,
    motion: AssistPressMotion,
    key: Modifier,
    message: String? = null,
) {
    Box(contentAlignment = Alignment.BottomStart) {
        AssistKeyArtwork(
            enabled = true, description = description, icon = icon, fullColorIcon = fullColorIcon,
            press = { motion.press.value }, ripple = { motion.ripple.value },
        )
        Box(Modifier.matchParentSize()) { Box(Modifier.overAssistKey().clip(CircleShape).then(key)) }
        if (message != null) {
            Surface(
                shape = CircleShape, color = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                // Ends before the rings around the key.
                modifier = Modifier.fillMaxWidth(AssistKeyArt.keyCenter.x - AssistKeyArt.KEY_RING / 2)
                    .padding(start = 12.dp, end = 8.dp, bottom = 10.dp).wrapContentWidth(Alignment.Start),
            ) {
                Text(message, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
    }
}

/** Follows the drawn key as the artwork scales, and never gets smaller than 48 dp. */
private fun Modifier.overAssistKey() = layout { measurable, constraints ->
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    val side = maxOf(48.dp.roundToPx(), (AssistKeyArt.KEY_RING * width).roundToInt())
    val target = measurable.measure(Constraints.fixed(side, side))
    layout(width, height) {
        target.place(
            (AssistKeyArt.keyCenter.x * width - side / 2f).roundToInt(),
            (AssistKeyArt.keyCenter.y * height - side / 2f).roundToInt(),
        )
    }
}

@Composable
internal fun rememberTourIcon(
    action: ActionSpec,
    catalog: LauncherAppCatalog<Bitmap>?,
    apps: LauncherAppCatalogState?,
): Pair<Painter, Boolean> {
    val snapshot = (apps as? LauncherAppCatalogState.Ready)?.snapshot
    val bitmap = if (action is ActionSpec.LaunchApp && catalog != null && snapshot != null) {
        rememberLauncherIcon(catalog, snapshot, action.component)
    } else null
    return assistActionPainter(action, bitmap) to (bitmap != null)
}

/** One tap, with no ripple of its own because the artwork shows the press. */
@Composable
internal fun tourKeyClick(label: String, onClick: () -> Unit): Modifier {
    val description = stringResource(R.string.assist_tour_key)
    return Modifier.clickable(
        interactionSource = null, indication = null, onClickLabel = label, role = Role.Button, onClick = onClick,
    ).semantics { contentDescription = description }
}

/**
 * Recognizes single, double and long presses. Timers, animations and half-finished gestures end
 * when [active] does, or when [choice] changes because a gesture was picked another way. [onHold] is called once a press is long enough, while it is still held.
 */
@Composable
internal fun tourKeyPractice(
    active: Boolean,
    choice: Int,
    motion: AssistPressMotion,
    onHold: () -> Unit,
    onGesture: (AssistGesture) -> Unit,
): Modifier {
    val practice = remember { AssistPracticeKey(SystemClock::uptimeMillis) }
    val scope = rememberCoroutineScope()
    val timer = remember { mutableStateOf<Job?>(null) }
    val recognized by rememberUpdatedState(onGesture)
    val held by rememberUpdatedState(onHold)
    val description = stringResource(R.string.assist_tour_key)
    val labels = AssistGesture.entries.map { it.label }

    DisposableEffect(active, choice) {
        onDispose {
            timer.value?.cancel()
            practice.cancel()
        }
    }
    LaunchedEffect(active) { if (!active) motion.reset() }
    if (!active) return Modifier.semantics { contentDescription = description }

    // Only the newest timer runs, and never before its time on the clock the recognizer uses.
    fun schedule(uptimeMillis: Long, block: () -> Unit) {
        timer.value?.cancel()
        timer.value = scope.launch {
            while (SystemClock.uptimeMillis() < uptimeMillis) {
                delay((uptimeMillis - SystemClock.uptimeMillis()).coerceAtLeast(1))
            }
            block()
        }
    }

    return Modifier
        .semantics {
            contentDescription = description
            role = Role.Button
            onClick(labels[AssistGesture.SINGLE.ordinal]) { recognized(AssistGesture.SINGLE); true }
            onLongClick(labels[AssistGesture.LONG.ordinal]) { recognized(AssistGesture.LONG); true }
            customActions = listOf(CustomAccessibilityAction(labels[AssistGesture.DOUBLE.ordinal]) {
                recognized(AssistGesture.DOUBLE); true
            })
        }
        .pointerInput(practice) {
            awaitEachGesture {
                awaitFirstDown().consume()
                practice.down()?.let { recognized(it) }
                scope.launch { motion.press.animateTo(1f) }
                schedule(SystemClock.uptimeMillis() + practice.longPressMillis) {
                    scope.launch { motion.ripple.snapTo(0f); motion.ripple.animateTo(1f) }
                    held()
                }
                val up = waitForUpOrCancellation()
                timer.value?.cancel()
                scope.launch { motion.press.animateTo(0f) }
                if (up == null) {
                    practice.cancel()
                    return@awaitEachGesture
                }
                up.consume()
                val gesture = practice.up()
                if (gesture != null) {
                    recognized(gesture)
                } else practice.deadline?.let { token ->
                    schedule(token.uptimeMillis) {
                        practice.onDeadline(token)?.let { recognized(it) }
                    }
                }
            }
        }
}
