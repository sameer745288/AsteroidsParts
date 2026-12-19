package dev.sam.asteroidsparts.features.glyph.calls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallAppEligibilityTest {
    private fun app(pkg: String, label: String = pkg) = InstalledCallingApp(pkg, label)
    private fun shown(vararg inventory: InstalledCallingApp, accounts: Set<String> = emptySet()) =
        CallAppEligibility.filter(inventory.toList(), accounts).map { it.packageName }

    @Test fun supportedAppNeedsNoCallingAccount() =
        assertEquals(listOf("com.whatsapp"), shown(app("com.whatsapp")))

    @Test fun unlistedAppQualifiesOnlyWithACallingAccount() {
        assertEquals(emptyList<String>(), shown(app("org.example.voip")))
        assertEquals(listOf("org.example.voip"), shown(app("org.example.voip"), accounts = setOf("org.example.voip")))
    }

    @Test fun launcherRecorderAndCallLikeNamesDoNotQualify() = assertEquals(emptyList<String>(),
        shown(app("org.example.gallery"), app("org.example.recorder", "Voice Recorder"), app("org.example.x", "Video Call")))

    /** Accounts of apps that are gone, disabled or excluded (the phone app) never add a row. */
    @Test fun onlyTheInventoryCanBeShown() = assertEquals(listOf("com.discord"),
        shown(app("com.discord"), accounts = setOf("com.android.dialer", "org.example.removed")))

    @Test fun duplicateActivitiesGiveOneRowAndOrderIsKept() = assertEquals(listOf("com.viber.voip", "com.discord"),
        shown(app("com.viber.voip"), app("com.discord"), app("com.viber.voip")))

    @Test fun aSimilarPackageNameIsNotTheSupportedApp() {
        assertTrue(CallAppEligibility.eligible("com.whatsapp", emptySet()))
        assertFalse(CallAppEligibility.eligible("com.whatsapp.fake", emptySet()))
    }
}
