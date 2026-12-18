package dev.sam.asteroidsparts.features.glyph.navigation

import dev.sam.asteroidsparts.features.glyph.controller.GlyphController
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.service.quicksettings.TileService
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import dev.sam.asteroidsparts.ui.theme.AsteroidsPartsTheme
import org.json.JSONArray
import org.json.JSONObject
import java.lang.ref.WeakReference
import java.util.UUID
import dev.sam.asteroidsparts.features.glyph.GlyphScreen
import dev.sam.asteroidsparts.features.glyph.controller.FlipToGlyphTileService

private const val EXTRA_SESSION = "dev.sam.asteroidsparts.GLYPH_SESSION"
private const val EXTRA_ROUTE = "dev.sam.asteroidsparts.GLYPH_ROUTE"

/** The Activity's immutable route, not a second in-app navigation back stack. */
internal class NativeGlyphNavigation(
    private val route: GlyphRoute,
    private val onOpen: (GlyphRoute) -> Unit,
    private val onClose: () -> Unit
) {
    fun value(slot: String): String? = route.value(slot)
    fun has(slot: String): Boolean = value(slot) != null
    fun index(slot: String, fallback: Int): Int = value(slot)?.toIntOrNull() ?: fallback
    fun open(slot: String, value: String = "1") = onOpen(route.child(slot, value))
    fun open(slot: String, value: Int) = open(slot, value.toString())
    fun close() = onClose()
}

internal val LocalGlyphNavigation = staticCompositionLocalOf<NativeGlyphNavigation> {
    error("Glyph navigation requires a GlyphWindowActivity")
}

/** One native window for the Glyph overview, one per child route for all subsettings. */
class GlyphActivity : GlyphWindowActivity()
class SubSettingsActivity : GlyphWindowActivity()

abstract class GlyphWindowActivity : ComponentActivity() {
    private var sessionId: String? = null
    private var openingChild = false
    private var closing = false
    private val isRoot get() = this is GlyphActivity

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Settings and SystemUI can launch the root alias. Only our private
        // subsettings activity can receive a session or route through Intent extras.
        val id = savedInstanceState?.getString(EXTRA_SESSION)
            ?: if (isRoot) UUID.randomUUID().toString() else intent.getStringExtra(EXTRA_SESSION)
        val segments = if (isRoot) arrayListOf() else
            savedInstanceState?.getStringArrayList(EXTRA_ROUTE)
                ?: intent.getStringArrayListExtra(EXTRA_ROUTE)
                ?: arrayListOf()
        val route = GlyphRoute.from(segments)
        if (id == null || runCatching { UUID.fromString(id).toString() }.getOrNull() != id ||
            route == null || isRoot != route.segments.isEmpty()) {
            finish()
            return
        }
        sessionId = id
        intent.putExtra(EXTRA_SESSION, id)
        intent.putStringArrayListExtra(EXTRA_ROUTE, ArrayList(route.segments))

        val store = GlyphSessions.acquire(applicationContext, id)
        val navigation = NativeGlyphNavigation(
            route = route,
            onOpen = { child ->
                if (!openingChild && !closing && !isFinishing) {
                    openingChild = true
                    startActivity(Intent(this, SubSettingsActivity::class.java).apply {
                        putExtra(EXTRA_SESSION, id)
                        putStringArrayListExtra(EXTRA_ROUTE, ArrayList(child.segments))
                    })
                }
            },
            onClose = {
                if (!closing && !isFinishing) {
                    closing = true
                    finish()
                }
            }
        )

        setContent {
            AsteroidsPartsTheme {
                CompositionLocalProvider(
                    LocalGlyphNavigation provides navigation,
                    LocalGlyphSession provides store
                ) {
                    GlyphScreen(onBack = navigation::close)
                }
            }
        }
        // SystemUI passes the originating tile component for QS preferences.
        // Open only the known child; a missing/unknown component stays on the overview.
        if (isRoot && savedInstanceState == null &&
            intent.action == TileService.ACTION_QS_TILE_PREFERENCES &&
            intent.getParcelableExtra(Intent.EXTRA_COMPONENT_NAME, ComponentName::class.java) ==
                ComponentName(this, FlipToGlyphTileService::class.java)
        ) {
            navigation.open("category", "Flip to Glyph")
        }
        // No back callback here: WindowManager owns cross-activity predictive back.
    }

    override fun onResume() {
        super.onResume()
        GlyphController.get(this).refresh()
        openingChild = false
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(EXTRA_SESSION, sessionId)
        outState.putStringArrayList(EXTRA_ROUTE, intent.getStringArrayListExtra(EXTRA_ROUTE))
    }

    override fun onDestroy() {
        super.onDestroy()
        // A fresh visit to Glyph starts a fresh UI prototype session, as before.
        // Configuration changes and process restoration retain the same session ID.
        if (isRoot && isFinishing) {
            sessionId?.let { GlyphSessions.release(applicationContext, it) }
        }
    }
}

/** Session-local Compose state shared by parent/child Activity instances.
 * Persist only UI prototype values for recreation after process death. No ROM/HAL writes.
 * Navigation and dialog visibility are deliberately not stored here.
 */
internal class GlyphSession(
    private val preferences: SharedPreferences,
    private val sessionId: String
) {
    private val states = mutableMapOf<String, MutableState<*>>()

    @Suppress("UNCHECKED_CAST")
    fun <T> state(key: String, initial: () -> MutableState<T>): MutableState<T> {
        states[key]?.let { return it as MutableState<T> }
        val backing = initial()
        val storageKey = "$sessionId/$key"
        preferences.getString(storageKey, null)?.let { saved ->
            runCatching {
                val raw = JSONObject(saved).get("value")
                val restored: Any? = when (raw) {
                    is JSONArray -> ArrayList<Any?>().apply {
                        for (i in 0 until raw.length()) add(raw.get(i))
                    }
                    JSONObject.NULL -> null
                    else -> raw
                }
                backing.value = restored as T
            }
        }
        val state = object : MutableState<T> by backing {
            override var value: T
                get() = backing.value
                set(value) {
                    if (backing.value == value) return
                    // Existing screen code replaces lists rather than mutating them in place.
                    val encoded = when (value) {
                        is Collection<*> -> JSONArray(value)
                        else -> value ?: JSONObject.NULL
                    }
                    preferences.edit().putString(storageKey, JSONObject().put("value", encoded).toString()).apply()
                    backing.value = value
                }
            override fun component1(): T = value
            override fun component2(): (T) -> Unit = { value = it }
        }
        states[key] = state
        return state
    }
}

private object GlyphSessions {
    private const val STORE = "glyph_ui_sessions"
    private val active = mutableMapOf<String, WeakReference<GlyphSession>>()

    fun acquire(context: Context, id: String): GlyphSession {
        active[id]?.get()?.let { return it }
        active.entries.removeAll { it.value.get() == null }
        val store = GlyphSession(context.getSharedPreferences(STORE, Context.MODE_PRIVATE), id)
        active[id] = WeakReference(store)
        return store
    }

    fun release(context: Context, id: String) {
        active.remove(id)
        val preferences = context.getSharedPreferences(STORE, Context.MODE_PRIVATE)
        val editor = preferences.edit()
        preferences.all.keys.filter { it.startsWith("$id/") }.forEach { editor.remove(it) }
        editor.apply()
    }
}

private val LocalGlyphSession = staticCompositionLocalOf<GlyphSession> {
    error("Glyph settings require a GlyphWindowActivity")
}

@Composable
internal fun currentGlyphSession(): GlyphSession = LocalGlyphSession.current

@Composable
internal fun <T> rememberGlyphState(key: String, initial: () -> MutableState<T>): MutableState<T> {
    val session = LocalGlyphSession.current
    return remember(session, key) { session.state(key, initial) }
}
