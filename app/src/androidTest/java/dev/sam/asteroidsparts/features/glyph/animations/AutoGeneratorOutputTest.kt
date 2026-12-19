package dev.sam.asteroidsparts.features.glyph.animations

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.sam.asteroidsparts.features.glyph.engine.GlyphAnimation
import dev.sam.asteroidsparts.features.glyph.engine.loadPattern
import dev.sam.asteroidsparts.features.glyph.pressDuringPlayback
import dev.sam.asteroidsparts.features.glyph.waitDuringPlayback
import dev.sam.asteroidsparts.ui.theme.AsteroidsPartsTheme
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AutoGeneratorOutputTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun onePreviewControlAndFourWorkingActions() {
        val activity = rule.activity
        val animation = activity.loadPattern("glyph/call/Dolphin.csv")
        val audio = File(activity.cacheDir, "glyph-preview-test.wav")
        PreviewWavWriter(audio, 8000, 1).use { writer ->
            writer.append(ByteBuffer.allocate(16000 * animation.frameCount / GlyphAnimation.FPS / 2 * 2).order(ByteOrder.nativeOrder()), false)
            writer.finish()
        }
        lateinit var model: GeneratorModel
        rule.runOnUiThread {
            model = ViewModelProvider(activity)[GeneratorModel::class.java]
            model.clip = GeneratedClip(animation, "test", audio)
        }
        rule.setContent { AsteroidsPartsTheme { AutoGeneratorScreen(false, .5f) {} } }

        rule.onNodeWithText("Play preview").assertDoesNotExist()
        rule.onAllNodesWithContentDescription("Play preview").assertCountEquals(1)
        for (title in listOf("Save animation", "Set call animation", "Set notification animation", "Export CSV"))
            rule.onNodeWithText(title).performScrollTo().assertIsEnabled().assertHasClickAction()
        rule.onNodeWithContentDescription("Play preview").performScrollTo()
        // Compose finders wait for an idle screen, which playback never gives them.
        rule.mainClock.autoAdvance = false
        rule.pressDuringPlayback("Play preview")
        rule.pressDuringPlayback("Stop preview")
        rule.waitDuringPlayback("Play preview")
        rule.mainClock.autoAdvance = true

        rule.onNodeWithText("Save animation").performScrollTo().performClick()
        rule.waitUntil(5_000) { model.saved != null && !model.busy }
        val id = model.saved!!
        rule.onAllNodesWithText(id, substring = true).assertCountEquals(0)
        rule.onNode(hasText(patternLabel(id)) and hasClickAction()).performScrollTo().assertIsDisplayed()

        val csv = File(activity.cacheDir, "export-test.csv")
        rule.runOnUiThread { model.prepareExport(); model.export(Uri.fromFile(csv)) }
        rule.waitUntil(5_000) { !model.busy && csv.length() > 0 }
        assertEquals(animation.frameCount, GlyphAnimation.parseCsv(csv.reader()).frameCount)
        rule.runOnUiThread { model.remove(id) }
        rule.waitUntil(5_000) { !model.busy }
        assertFalse(id in model.library)
        csv.delete()
    }
}
