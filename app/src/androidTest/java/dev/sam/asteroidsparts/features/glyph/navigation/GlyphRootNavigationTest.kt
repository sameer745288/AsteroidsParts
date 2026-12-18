package dev.sam.asteroidsparts.features.glyph.navigation

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GlyphRootNavigationTest {
    @Test
    fun rootIgnoresCallerNavigationExtrasAndRestoresItsOwnSession() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val sessionExtra = "dev.sam.asteroidsparts.GLYPH_SESSION"
        val routeExtra = "dev.sam.asteroidsparts.GLYPH_ROUTE"
        val callerSession = "342cb74d-08c2-43ff-b1aa-3f4c53b0234f"
        val intent = Intent(target, GlyphActivity::class.java)
            .putExtra(sessionExtra, callerSession)
            .putStringArrayListExtra(routeExtra, arrayListOf("category", "Flip to Glyph"))

        ActivityScenario.launch<GlyphActivity>(intent).use { scenario ->
            var session: String? = null
            scenario.onActivity { activity ->
                session = activity.intent.getStringExtra(sessionExtra)
                assertNotNull(session)
                assertNotEquals(callerSession, session)
                assertEquals(emptyList<String>(), activity.intent.getStringArrayListExtra(routeExtra))
            }
            scenario.recreate()
            scenario.onActivity { activity ->
                assertEquals(session, activity.intent.getStringExtra(sessionExtra))
                assertEquals(emptyList<String>(), activity.intent.getStringArrayListExtra(routeExtra))
            }
        }
    }
}
