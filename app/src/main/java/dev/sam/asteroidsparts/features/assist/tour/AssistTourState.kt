package dev.sam.asteroidsparts.features.assist.tour

import androidx.annotation.StringRes
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import dev.sam.asteroidsparts.R
import dev.sam.asteroidsparts.features.actions.ActionSpec
import dev.sam.asteroidsparts.features.actions.ActionSpecCodec
import dev.sam.asteroidsparts.features.actions.BuiltInFunction
import dev.sam.asteroidsparts.features.assist.AssistGesture
import dev.sam.asteroidsparts.features.assist.AssistPickerTab
import dev.sam.asteroidsparts.features.assist.assistPickerTab

internal enum class AssistTourPage(@get:StringRes val title: Int, @get:StringRes val body: Int) {
    Meet(R.string.assist_tour_meet_title, R.string.assist_tour_meet_body),
    Gestures(R.string.assist_tour_gestures_title, R.string.assist_tour_gestures_body),
    /** Its heading is the chosen gesture. */
    Action(R.string.assist_gestures, R.string.assist_tour_action_body),
    Sound(R.string.assist_tour_sound_title, R.string.assist_tour_sound_body),
    Pocket(R.string.assist_tour_pocket_title, R.string.assist_tour_pocket_body),
    Done(R.string.assist_tour_done_title, R.string.assist_tour_done_body),
}

/** In the order of the real cycling action. */
internal val tourSoundModes = listOf(
    BuiltInFunction.RINGER_NORMAL, BuiltInFunction.RINGER_VIBRATE, BuiltInFunction.RINGER_SILENT,
)

internal enum class TourPressResult { ScreenOffDisabled, SensorCovered, SensorClear, DetectionOff }

/** What a key press with the screen off does, in the order the real runtime checks it. */
internal fun tourPressResult(pocketDetection: Boolean, screenOff: Boolean, covered: Boolean) = when {
    !screenOff -> TourPressResult.ScreenOffDisabled
    !pocketDetection -> TourPressResult.DetectionOff
    covered -> TourPressResult.SensorCovered
    else -> TourPressResult.SensorClear
}

/** Everything the tour changes. It lives in saved instance state only and never reaches a setting. */
internal data class AssistTourState(
    val page: AssistTourPage = AssistTourPage.Meet,
    val practiceOn: Boolean = false,
    val gesture: AssistGesture = AssistGesture.SINGLE,
    val choices: List<ActionSpec> = AssistGesture.entries.map { ActionSpec.None },
    /** The unconfirmed choice while a shortcut is edited from the last page. */
    val draft: ActionSpec? = null,
    val chosenTab: AssistPickerTab? = null,
    val soundMode: Int = 0,
    val pocketDetection: Boolean = true,
    val screenOff: Boolean = true,
    val covered: Boolean = true,
) {
    val editing get() = draft != null
    val selected get() = draft ?: choice(gesture)
    val tab get() = assistPickerTab(selected, chosenTab)
    val pressResult get() = tourPressResult(pocketDetection, screenOff, covered)
    val canGoBack get() = page != AssistTourPage.Meet

    fun choice(gesture: AssistGesture) = choices[gesture.ordinal]

    /** The primary button. The last page has nothing after it. */
    fun next(): AssistTourState =
        if (draft != null) {
            copy(choices = choices.toMutableList().also { it[gesture.ordinal] = draft }).closeEditor()
        } else AssistTourPage.entries.getOrNull(page.ordinal + 1)?.let(::open) ?: this

    /** Leaving an edit drops the draft. The first page has nothing before it. */
    fun back(): AssistTourState =
        if (editing) closeEditor()
        else AssistTourPage.entries.getOrNull(page.ordinal - 1)?.let(::open) ?: this

    fun skip() = open(AssistTourPage.Done)

    fun edit(gesture: AssistGesture) =
        copy(page = AssistTourPage.Action, gesture = gesture, draft = choice(gesture), chosenTab = null)

    fun choose(action: ActionSpec) =
        if (editing) copy(draft = action)
        else copy(choices = choices.toMutableList().also { it[gesture.ordinal] = action })

    fun cycleSound() = copy(soundMode = (soundMode + 1) % tourSoundModes.size)

    private fun closeEditor() = copy(draft = null).open(AssistTourPage.Done)

    private fun open(page: AssistTourPage) = copy(
        page = page, draft = null, chosenTab = null,
        soundMode = if (page == AssistTourPage.Sound) 0 else soundMode,
    )

    companion object {
        val Saver: Saver<AssistTourState, Any> = listSaver(
            save = { state ->
                listOf(
                    state.page.name, state.gesture.name, state.chosenTab?.name, state.practiceOn, state.soundMode,
                    state.pocketDetection, state.screenOff, state.covered, state.draft?.let(ActionSpecCodec::encode),
                ) + state.choices.map(ActionSpecCodec::encode)
            },
            restore = { saved ->
                AssistTourState(
                    page = AssistTourPage.valueOf(saved[0] as String),
                    gesture = AssistGesture.valueOf(saved[1] as String),
                    chosenTab = (saved[2] as String?)?.let(AssistPickerTab::valueOf),
                    practiceOn = saved[3] as Boolean,
                    soundMode = saved[4] as Int,
                    pocketDetection = saved[5] as Boolean,
                    screenOff = saved[6] as Boolean,
                    covered = saved[7] as Boolean,
                    draft = (saved[8] as String?)?.let(ActionSpecCodec::decode),
                    choices = saved.drop(9).map { ActionSpecCodec.decode(it as String) },
                )
            },
        )
    }
}
