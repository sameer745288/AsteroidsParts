package dev.sam.asteroidsparts.features.glyph.calls

import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.sam.asteroidsparts.features.glyph.notifications.AppSpecificScreen
import dev.sam.asteroidsparts.features.glyph.notifications.NotificationAppItem
import dev.sam.asteroidsparts.ui.theme.AsteroidsPartsTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CallAppsUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private var apps by mutableStateOf<List<NotificationAppItem>?>(null)

    private fun show() = rule.setContent {
        AsteroidsPartsTheme {
            AppSpecificScreen(apps = apps, noApps = "No supported calling apps installed", controlsEnabled = true,
                // Saved rules, one of them for an app that does not qualify.
                isChecked = { it in setOf("com.whatsapp", "org.example.gallery") },
                summary = { "Dolphin" }, switchDescription = { it }, help = "", onCheckedChange = { _, _ -> },
                onAppClick = {}, onBack = {}, first = CallAppEligibility.supported)
        }
    }

    @Test fun loadingEmptyAndNoMatchAreDifferent() {
        show()
        rule.onNodeWithText("No supported calling apps installed").assertDoesNotExist()
        apps = emptyList()
        rule.onNodeWithText("No supported calling apps installed").assertExists()
        apps = listOf(NotificationAppItem("com.whatsapp", "WhatsApp", null))
        rule.onNodeWithText("WhatsApp").assertExists()
        rule.onNodeWithText("Dolphin").assertExists()
        rule.onNodeWithText("org.example.gallery").assertDoesNotExist()
        rule.onNode(hasSetTextAction()).performTextInput("gallery")
        rule.onNodeWithText("No matching apps").assertExists()
    }

    /** Real packages: calls shows a subset, and the shared inventory for Notifications stays whole. */
    @Test fun installedUnrelatedAppsStayOutOfCallsOnly() = runBlocking {
        val all = InstalledCallingApps.list(rule.activity).map { it.packageName }
        val calls = CallAppEligibility.list(rule.activity).map { it.packageName }
        assertTrue(all.isNotEmpty())
        assertTrue(all.containsAll(calls))
        assertTrue("com.android.settings" in all)
        assertFalse("com.android.settings" in calls)
        assertFalse(rule.activity.packageName in calls)
    }
}
