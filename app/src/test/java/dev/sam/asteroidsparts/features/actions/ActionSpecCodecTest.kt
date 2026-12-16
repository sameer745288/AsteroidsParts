package dev.sam.asteroidsparts.features.actions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ActionSpecCodecTest {
    @Test fun allActionKindsRoundTripWithStableStoredIds() {
        val codec = ActionSpecCodec
        assertEquals("none", codec.encode(ActionSpec.None))
        assertEquals(ActionSpec.None, codec.decode("none"))
        for (function in BuiltInFunction.entries) {
            val action = ActionSpec.Function(function)
            assertEquals("function:${function.persistentId}", codec.encode(action))
            assertEquals(action, codec.decode(codec.encode(action)))
        }
        val launcher = ActionSpec.LaunchApp(LauncherComponent("dev.example", "dev.example.Settings\$Alias"))
        assertEquals("app:dev.example/dev.example.Settings\$Alias", codec.encode(launcher))
        assertEquals(launcher, codec.decode(codec.encode(launcher)))
    }

    @Test fun samePackageLauncherAliasesKeepDistinctAssignments() {
        val first = ActionSpecCodec.decode("app:dev.example/dev.example.Main")
        val second = ActionSpecCodec.decode("app:dev.example/dev.example.Alias")
        assertNotEquals(ActionSpec.None, first)
        assertNotEquals(ActionSpec.None, second)
        assertNotEquals(first, second)
    }

    @Test fun unknownAndMalformedRecordsFailClosed() {
        for (value in listOf(
            null, "", "function", "function:GLYPH_TORCH", "function:future_function", "app",
            "app:dev.example", "app:/dev.example.Main", "app:dev.example/", "app:dev.example/.Main",
            "app:dev.example/dev.example/Main", "app:dev example/dev.example.Main",
            "app:dev.example/dev.example.Main Activity", "url:https://example.dev",
        )) {
            assertEquals(value, ActionSpec.None, ActionSpecCodec.decode(value))
        }
    }
}
