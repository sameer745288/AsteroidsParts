package dev.sam.asteroidsparts.features.assist.tour

import androidx.compose.runtime.saveable.SaverScope
import dev.sam.asteroidsparts.features.actions.ActionSpec
import dev.sam.asteroidsparts.features.actions.BuiltInFunction
import dev.sam.asteroidsparts.features.actions.LauncherComponent
import dev.sam.asteroidsparts.features.assist.AssistGesture
import dev.sam.asteroidsparts.features.assist.AssistPickerTab
import dev.sam.asteroidsparts.features.assist.availableAssistFunctions
import org.junit.Assert.*
import org.junit.Test

class AssistTourStateTest {
    private val flashlight = ActionSpec.Function(BuiltInFunction.REAR_FLASHLIGHT)
    private val cycle = ActionSpec.Function(BuiltInFunction.RINGER_CYCLE)
    private val app = ActionSpec.LaunchApp(LauncherComponent("dev.example", "dev.example.Alias"))

    @Test fun pagesRunInOrderAndBackReturnsOne() {
        var tour = AssistTourState()
        assertFalse(tour.canGoBack)
        assertEquals(tour, tour.back())
        val seen = mutableListOf(tour.page)
        repeat(5) { tour = tour.next(); seen += tour.page }
        assertEquals(AssistTourPage.entries, seen)
        assertEquals(tour, tour.next())
        repeat(5) { tour = tour.back(); assertEquals(AssistTourPage.entries[4 - it], tour.page) }
    }

    @Test fun skipOpensTheLastPageAndKeepsChoices() {
        val tour = AssistTourState().choose(flashlight).skip()
        assertEquals(AssistTourPage.Done, tour.page)
        assertEquals(flashlight, tour.choice(AssistGesture.SINGLE))
        assertEquals(AssistTourPage.Pocket, tour.back().page)
    }

    @Test fun eachGestureKeepsItsOwnChoiceAndTabsChangeNothing() {
        val tour = AssistTourState(page = AssistTourPage.Action)
            .choose(flashlight)
            .copy(gesture = AssistGesture.DOUBLE).choose(app)
            .copy(gesture = AssistGesture.LONG).choose(cycle)
        assertEquals(listOf(flashlight, app, cycle), tour.choices)
        val apps = tour.copy(chosenTab = AssistPickerTab.Apps)
        assertEquals(AssistPickerTab.Apps, apps.tab)
        assertEquals(cycle, apps.selected)
        assertEquals(AssistTourPage.Gestures, tour.back().page)
    }

    @Test fun doneSavesOnlyTheEditedShortcutAndBackDropsIt() {
        val start = AssistTourState(page = AssistTourPage.Done, choices = listOf(flashlight, app, cycle))
        val editor = start.edit(AssistGesture.DOUBLE)
        assertEquals(AssistTourPage.Action, editor.page)
        assertEquals(AssistPickerTab.Apps, editor.tab)
        assertEquals(AssistPickerTab.Functions, start.edit(AssistGesture.SINGLE).tab)

        val changed = editor.choose(ActionSpec.None)
        assertEquals("not saved before Done", start.choices, changed.choices)
        val done = changed.next()
        assertEquals(AssistTourPage.Done, done.page)
        assertEquals(listOf(flashlight, ActionSpec.None, cycle), done.choices)
        assertFalse(done.editing)

        val canceled = changed.back()
        assertEquals(AssistTourPage.Done, canceled.page)
        assertEquals(start.choices, canceled.choices)
        assertFalse(canceled.editing)
    }

    @Test fun soundStartsAtNormalAndComesBackToIt() {
        var tour = AssistTourState(page = AssistTourPage.Action, soundMode = 2).next()
        val modes = List(4) { tourSoundModes[tour.soundMode].also { tour = tour.cycleSound() } }
        assertEquals(listOf(BuiltInFunction.RINGER_NORMAL, BuiltInFunction.RINGER_VIBRATE,
            BuiltInFunction.RINGER_SILENT, BuiltInFunction.RINGER_NORMAL), modes)
    }

    @Test fun pocketOutcomes() {
        for (pocket in listOf(true, false)) for (covered in listOf(true, false)) {
            assertEquals(TourPressResult.ScreenOffDisabled, tourPressResult(pocket, screenOff = false, covered))
        }
        assertEquals(TourPressResult.SensorCovered, tourPressResult(true, screenOff = true, covered = true))
        assertEquals(TourPressResult.SensorClear, tourPressResult(true, screenOff = true, covered = false))
        assertEquals(TourPressResult.DetectionOff, tourPressResult(false, screenOff = true, covered = true))
        assertEquals(TourPressResult.DetectionOff, tourPressResult(false, screenOff = true, covered = false))
    }

    @Test fun rotationKeepsEverything() {
        for (tour in listOf(
            AssistTourState(),
            AssistTourState(AssistTourPage.Action, true, AssistGesture.LONG, listOf(flashlight, app, cycle), app,
                AssistPickerTab.Functions, 2, pocketDetection = false, screenOff = false, covered = false),
        )) {
            val saved = with(AssistTourState.Saver) { SaverScope { true }.save(tour) }!!
            assertEquals(tour, AssistTourState.Saver.restore(saved))
        }
    }

    @Test fun onlySupportedActionsAreOffered() {
        fun offered(system: Boolean, launch: Boolean) =
            availableAssistFunctions(system, launch).values.flatten().mapNotNull { (it.first as? ActionSpec.Function)?.function }
        assertEquals(BuiltInFunction.entries.toSet(), offered(system = true, launch = false).toSet())
        val app = offered(system = false, launch = false)
        assertFalse(BuiltInFunction.OPEN_CAMERA in app)
        assertFalse(BuiltInFunction.OPEN_WALLET in app)
        assertTrue(BuiltInFunction.RINGER_CYCLE in app)
        val debug = offered(system = false, launch = true)
        assertTrue(BuiltInFunction.OPEN_CAMERA in debug)
        assertFalse(BuiltInFunction.OPEN_WALLET in debug)
        assertTrue(availableAssistFunctions(false, false).values.all { it.isNotEmpty() })
    }
}
