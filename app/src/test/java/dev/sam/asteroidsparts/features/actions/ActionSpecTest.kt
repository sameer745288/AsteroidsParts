package dev.sam.asteroidsparts.features.actions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionSpecTest {
    @Test fun builtInFunctionsHaveUniqueStableIds() {
        val ids = BuiltInFunction.entries.map { it.persistentId }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.all { it.matches(Regex("[a-z][a-z_]*")) })
        assertEquals("glyph_torch", BuiltInFunction.GLYPH_TORCH.persistentId)
        assertEquals("media_play_pause", BuiltInFunction.MEDIA_PLAY_PAUSE.persistentId)
    }

    @Test fun aLaunchAssignmentIdentifiesTheActivityOrAlias() {
        val component = LauncherComponent("dev.example", "dev.example.Main")
        val launch = ActionSpec.LaunchApp(component)
        assertEquals(launch, ActionSpec.LaunchApp(component.copy()))
        assertNotEquals(launch, ActionSpec.LaunchApp(component.copy(className = "dev.example.Alias")))
        assertNotEquals(launch, ActionSpec.LaunchApp(component.copy(packageName = "dev.other")))
        assertNotEquals(launch, ActionSpec.Function(BuiltInFunction.HOME))
        assertNotEquals(launch, ActionSpec.None)
    }

    @Test fun componentRequiresBothPartsAndAResolvedClassName() {
        for ((packageName, className) in listOf(
            "" to "dev.example.Main",
            "dev.example" to "",
            "dev.example" to ".Main",
            "dev.example" to "dev.example/Main",
            "dev example" to "dev.example.Main",
        )) {
            assertThrows(IllegalArgumentException::class.java) {
                LauncherComponent(packageName, className)
            }
        }
    }
}
