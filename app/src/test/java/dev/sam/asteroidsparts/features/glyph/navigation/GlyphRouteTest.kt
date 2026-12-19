package dev.sam.asteroidsparts.features.glyph.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GlyphRouteTest {
    private fun category(value: String) = GlyphRoute.Root.child("category", value)

    @Test fun everyCategoryRestores() {
        for (name in listOf("Calls", "Notifications", "Flip to Glyph", "Charging",
            "Progress", "Music & audio", "Schedules", "Auto Generator", "Charging & progress")) {
            val route = category(name)
            assertEquals(name, route.value("category"))
            assertEquals(route, GlyphRoute.from(route.segments))
        }
    }

    @Test fun nestedCallPagesRestore() {
        val calls = category("Calls")
        val routes = listOf(
            calls.child("call-pattern", "1"),
            calls.child("contacts", "1"),
            calls.child("contacts", "1").child("contact", "0"),
            calls.child("contacts", "1").child("contact", "0").child("contact-pattern", "1"),
            calls.child("call-app", "0"),
            calls.child("call-app", "0").child("call-app-pattern", "1")
        )
        routes.forEach { assertEquals(it, GlyphRoute.from(it.segments)) }
    }

    @Test fun callAppSpecificPagesRestore() {
        val apps = category("Calls").child("call-apps", "1")
        val app = apps.child("call-app", "pkg:com.whatsapp")
        listOf(apps, app, app.child("call-app-pattern", "1"))
            .forEach { assertEquals(it, GlyphRoute.from(it.segments)) }
        assertNull(GlyphRoute.from(listOf("category=Calls", "call-apps=0")))
        assertNull(GlyphRoute.from(listOf("category=Notifications", "call-apps=1")))
    }

    @Test fun nestedNotificationPagesRestore() {
        val notifications = category("Notifications")
        val app = notifications.child("notification-app", "0")
        val essential = notifications.child("essential", "1")
        val routes = listOf(
            notifications.child("notification-pattern", "1"), app,
            app.child("notification-editor", "-2"),
            app.child("notification-editor", "0"),
            app.child("notification-editor", "-2").child("notification-editor-pattern", "1"),
            app.child("notification-editor", "0").child("notification-editor-pattern", "1"),
            essential, essential.child("essential-rule", "-1"),
            essential.child("essential-rule", "0"),
            essential.child("essential-rule", "-1").child("essential-apps", "1"),
            essential.child("essential-rule", "0").child("essential-apps", "1")
        )
        routes.forEach { assertEquals(it, GlyphRoute.from(it.segments)) }
    }

    @Test fun notificationAppSpecificPagesRestore() {
        val apps = category("Notifications").child("notification-apps", "1")
        val app = apps.child("notification-app", "pkg:com.whatsapp")
        val editor = app.child("notification-editor", "-2")
        val picker = editor.child("notification-editor-pattern", "1")
        listOf(apps, app, editor, picker).forEach { assertEquals(it, GlyphRoute.from(it.segments)) }
        assertNull(GlyphRoute.from(listOf("category=Notifications", "notification-apps=0")))
        assertNull(GlyphRoute.from(listOf("category=Notifications", "notification-apps=1", "essential=1")))
    }

    @Test fun otherFullScreenPickersRestore() {
        val routes = listOf(
            category("Flip to Glyph").child("flip-pattern", "1"),
            category("Progress").child("media-apps", "1"),
            category("Charging & progress").child("legacy-media-apps", "1")
        )
        routes.forEach { assertEquals(it, GlyphRoute.from(it.segments)) }
    }

    @Test fun invalidOrOutOfOrderRoutesAreRejected() {
        listOf(
            listOf("contacts=1"),
            listOf("category=Unknown"),
            listOf("category=Calls", "notification-pattern=1"),
            listOf("category=Calls", "contact=0"),
            listOf("category=Calls", "call-app=-1"),
            listOf("category=Calls", "call-pattern=1", "contact=0"),
            listOf("category=Notifications", "essential=1", "essential-rule=-2"),
            listOf("category=Notifications", "notification-app=0", "notification-editor=-1"),
            listOf("category=Progress", "media-apps=0"),
            listOf("category=Charging", "media-apps=1")
        ).forEach { assertNull(GlyphRoute.from(it)) }
    }

    @Test fun creatingChildDoesNotMutateParent() {
        val parent = category("Calls")
        val child = parent.child("contacts", "1")
        assertNull(parent.value("contacts"))
        assertEquals("1", child.value("contacts"))
        assertEquals(listOf("category=Calls"), parent.segments)
    }
}
