package dev.sam.asteroidsparts.features.glyph.data

import dev.sam.asteroidsparts.features.glyph.schedule.GlyphSchedule
import android.content.Context
import dev.sam.asteroidsparts.features.glyph.engine.GlyphFillDirection
import android.util.Log
import android.widget.Toast
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.SharedPreferencesMigration
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException
import org.json.JSONArray
import org.json.JSONObject

internal sealed interface GlyphSettingsState {
    data object Loading : GlyphSettingsState
    /** [introVersion] is the newest Glyph introduction this user finished, 0 for none. */
    data class Ready(val settings: GlyphSettings, val introVersion: Int = 0) : GlyphSettingsState
    data object Unavailable : GlyphSettingsState
}

private val Context.glyphDataStore by preferencesDataStore(
    name = "glyph_settings",
    produceMigrations = { context ->
        listOf(SharedPreferencesMigration(context, "glyph_indicator_settings", setOf("charging_strip")))
    },
)

/** One application-scoped repository; DataStore is the sole durable settings source. */
internal class GlyphSettingsRepository(
    private val store: DataStore<Preferences>,
    scope: CoroutineScope,
    private val onWriteFailure: (Exception) -> Unit = {},
) {
    private object Keys {
        val introVersion = intPreferencesKey("glyph_intro_version")
        val schedule = booleanPreferencesKey("schedule_enabled")
        val start = intPreferencesKey("schedule_start")
        val end = intPreferencesKey("schedule_end")
        val days = intPreferencesKey("schedule_days")
        val enabled = booleanPreferencesKey("enabled")
        val brightness = intPreferencesKey("brightness_level")
        val batterySaver = booleanPreferencesKey("battery_saver")
        val flip = booleanPreferencesKey("flip_enabled")
        val flipAnimation = booleanPreferencesKey("flip_animation_enabled")
        val flipPattern = stringPreferencesKey("flip_pattern")
        val flipRinger = stringPreferencesKey("flip_ringer_mode")
        val callEnabled = booleanPreferencesKey("call_enabled")
        val callPattern = stringPreferencesKey("call_pattern")
        val callReversed = booleanPreferencesKey("call_reversed")
        val callSync = booleanPreferencesKey("call_sync")
        val appCalls = stringPreferencesKey("app_call_rules")
        val contactCalls = stringPreferencesKey("contact_call_rules")
        val notificationEnabled = booleanPreferencesKey("notification_enabled")
        val notificationSync = booleanPreferencesKey("notification_sync")
        val notificationReversed = booleanPreferencesKey("notification_reversed")
        val notificationApps = stringPreferencesKey("notification_app_rules")
        val notificationChannels = stringPreferencesKey("notification_channel_catalog")
        val notificationPattern = stringPreferencesKey("notification_pattern")
        val essentialRules = stringPreferencesKey("essential_notification_rules")
        val essentialTimeout = stringPreferencesKey("essential_notification_timeout")
        val charging = booleanPreferencesKey("charging_enabled")
        val chargingShake = booleanPreferencesKey("charging_shake_enabled")
        val strip = stringPreferencesKey("charging_strip")
        val chargingDirection = stringPreferencesKey("charging_direction")
        val progressStrip = stringPreferencesKey("progress_strip")
        val progressDirection = stringPreferencesKey("progress_direction")
        val progress = booleanPreferencesKey("progress_enabled")
        val mediaProgress = booleanPreferencesKey("media_progress_enabled")
        val mediaProgressApps = stringSetPreferencesKey("media_progress_apps")
        val volume = booleanPreferencesKey("volume_indicator_enabled")
    }

    private fun decodeSchedule(prefs: Preferences): GlyphSchedule {
        val fields = prefs.asMap()
        return GlyphSchedule.restore(fields[Keys.schedule] as? Boolean, fields[Keys.start] as? Int,
            fields[Keys.end] as? Int, fields[Keys.days] as? Int)
    }

    private fun decode(prefs: Preferences): GlyphSettings = GlyphSettings(
        schedule = decodeSchedule(prefs),
        enabled = prefs[Keys.enabled] ?: true,
        brightnessLevel = GlyphSettings.restoreBrightness(prefs[Keys.brightness]),
        batterySaver = prefs[Keys.batterySaver] ?: false,
        flipToGlyphEnabled = prefs[Keys.flip] ?: false,
        flipAnimationEnabled = prefs[Keys.flipAnimation] ?: false,
        flipPattern = prefs[Keys.flipPattern] ?: "Use notification animation (forwards-reverse)",
        flipRingerMode = FlipRingerMode.restore(prefs[Keys.flipRinger]),
        callEnabled = prefs[Keys.callEnabled] ?: false,
        callPattern = prefs[Keys.callPattern] ?: "Dolphin",
        callReversed = prefs[Keys.callReversed] ?: false,
        callSync = prefs[Keys.callSync] ?: true,
        appCalls = decodeAppCalls(prefs[Keys.appCalls]),
        contactCalls = decodeContactCalls(prefs[Keys.contactCalls]),
        notificationEnabled = prefs[Keys.notificationEnabled] ?: false,
        notificationSync = prefs[Keys.notificationSync] ?: true,
        notificationReversed = prefs[Keys.notificationReversed] ?: false,
        notificationApps = decodeNotificationApps(prefs[Keys.notificationApps]),
        notificationChannels = decodeNotificationChannels(prefs[Keys.notificationChannels]),
        notificationPattern = prefs[Keys.notificationPattern] ?: "Sharp",
        essentialRules = decodeEssentialRules(prefs[Keys.essentialRules]),
        essentialTimeout = EssentialNotificationTimeout.restore(prefs[Keys.essentialTimeout]),
        chargingEnabled = prefs[Keys.charging] ?: false,
        chargingShakeEnabled = prefs[Keys.chargingShake] ?: true,
        chargingStrip = GlyphSettings.restoreStrip(prefs[Keys.strip]),
        chargingDirection = GlyphFillDirection.restore(prefs[Keys.chargingDirection]),
        progressStrip = GlyphSettings.restoreProgressStrip(prefs[Keys.progressStrip]),
        progressDirection = GlyphFillDirection.restore(prefs[Keys.progressDirection]),
        progressEnabled = prefs[Keys.progress] ?: false,
        mediaProgressEnabled = prefs[Keys.mediaProgress] ?: false,
        mediaProgressApps = prefs[Keys.mediaProgressApps].orEmpty().filter { it.isNotBlank() }.toSet(),
        musicVisualizerEnabled = MusicVisualizationPreferences.enabled(prefs),
        musicAnimationStyle = MusicVisualizationPreferences.style(prefs),
        musicVisualizerMode = MusicVisualizationPreferences.mode(prefs),
        volumeIndicatorEnabled = prefs[Keys.volume] ?: false,
        volumeIndicatorStyle = VolumeIndicatorPreferences.style(prefs),
    )

    private fun decodeEssentialRules(raw: String?): List<EssentialNotificationRule> {
        val array = runCatching { JSONArray(raw ?: "[]") }.getOrNull() ?: return emptyList()
        fun strings(item: JSONObject, key: String): List<String>? {
            val values = item.optJSONArray(key) ?: return null
            return buildList {
                for (i in 0 until values.length()) {
                    val value = values.opt(i) as? String ?: return null
                    if (value.isBlank()) return null
                    add(value)
                }
            }.distinct()
        }
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val id = item.opt("id") as? String ?: continue
                val name = item.opt("name") as? String ?: continue
                val apps = strings(item, "apps") ?: continue
                val keywords = strings(item, "keywords") ?: continue
                val rule = EssentialNotificationRule(id, name, apps, keywords)
                if (rule.valid && none { it.id == id }) add(rule)
            }
        }
    }

    private fun encodeEssentialRules(rules: List<EssentialNotificationRule>): String = JSONArray().apply {
        for (rule in rules) put(JSONObject().put("id", rule.id).put("name", rule.name)
            .put("apps", JSONArray(rule.apps)).put("keywords", JSONArray(rule.keywords)))
    }.toString()

    private fun decodeNotificationApps(raw: String?): Map<String, AppNotificationRule> {
        val json = runCatching { JSONObject(raw ?: "{}") }.getOrNull() ?: return emptyMap()
        return buildMap {
            for (key in json.keys()) {
                val item = json.optJSONObject(key) ?: continue
                if (key.isBlank()) continue
                val pattern = if (item.isNull("pattern")) null else item.optString("pattern").takeIf { it.isNotBlank() }
                val channels = item.optJSONObject("channels")
                val channelRules = buildMap {
                    if (channels != null) for (id in channels.keys()) {
                        val channel = channels.optJSONObject(id) ?: continue
                        if (id.isBlank() || id.length > NotificationChannelCatalog.MAX_ID_LENGTH) continue
                        val selected = if (channel.isNull("pattern")) null else channel.optString("pattern").takeIf { it.isNotBlank() }
                        put(id, ChannelNotificationRule(channel.optBoolean("enabled", true), selected, channel.optBoolean("reverse")))
                    }
                }
                put(key, AppNotificationRule(item.optBoolean("enabled"), pattern, item.optBoolean("reverse"), channelRules))
            }
        }
    }

    private fun encodeNotificationApps(rules: Map<String, AppNotificationRule>): String = JSONObject().apply {
        for ((key, rule) in rules) {
            put(key, JSONObject().put("enabled", rule.enabled).put("pattern", rule.pattern ?: JSONObject.NULL)
                .put("reverse", rule.reverse).put("channels", JSONObject().apply {
                    for ((id, channel) in rule.channels) put(id, JSONObject()
                        .put("enabled", channel.enabled).put("pattern", channel.pattern ?: JSONObject.NULL)
                        .put("reverse", channel.reverse))
                }))
        }
    }.toString()

    private fun decodeNotificationChannels(raw: String?): Map<String, Map<String, String>> {
        val json = runCatching { JSONObject(raw ?: "{}") }.getOrNull() ?: return emptyMap()
        val observations = buildList {
            for (pkg in json.keys()) {
                val channels = json.optJSONObject(pkg) ?: continue
                for (id in channels.keys()) add(ObservedNotificationChannel(pkg, id, channels.optString(id)))
            }
        }
        return NotificationChannelCatalog.merge(emptyMap(), observations)
    }

    private fun encodeNotificationChannels(catalog: Map<String, Map<String, String>>): String = JSONObject().apply {
        for ((pkg, channels) in catalog) put(pkg, JSONObject().apply {
            for ((id, label) in channels) put(id, label)
        })
    }.toString()

    /** Discover channels even for disabled apps; no-op for unchanged observations. */
    fun recordNotificationChannels(observations: List<ObservedNotificationChannel>) {
        if (observations.isEmpty()) return
        val current = (state.value as? GlyphSettingsState.Ready)?.settings?.notificationChannels
        if (current != null && NotificationChannelCatalog.merge(current, observations) == current) return
        submit { old -> old.copy(notificationChannels = NotificationChannelCatalog.merge(old.notificationChannels, observations)) }
    }

    private fun decodeAppCalls(raw: String?): Map<String, AppCallRule> {
        val json = runCatching { JSONObject(raw ?: "{}") }.getOrNull() ?: return emptyMap()
        return buildMap {
            for (key in json.keys()) {
                val item = json.optJSONObject(key) ?: continue
                val pattern = item.optString("pattern")
                if (key.isNotBlank() && pattern.isNotBlank()) {
                    put(key, AppCallRule(item.optBoolean("enabled"), pattern, item.optBoolean("reverse")))
                }
            }
        }
    }

    private fun encodeAppCalls(rules: Map<String, AppCallRule>): String = JSONObject().apply {
        for ((key, rule) in rules) {
            put(key, JSONObject().put("enabled", rule.enabled).put("pattern", rule.pattern).put("reverse", rule.reverse))
        }
    }.toString()

    private fun decodeContactCalls(raw: String?): Map<String, ContactCallRule> {
        val json = runCatching { JSONObject(raw ?: "{}") }.getOrNull() ?: return emptyMap()
        return buildMap {
            for (key in json.keys()) {
                val item = json.optJSONObject(key) ?: continue
                val pattern = item.optString("pattern")
                if (key.isNotBlank() && pattern.isNotBlank()) {
                    put(key, ContactCallRule(pattern, item.optBoolean("reverse")))
                }
            }
        }
    }

    private fun encodeContactCalls(rules: Map<String, ContactCallRule>): String = JSONObject().apply {
        for ((key, rule) in rules) {
            put(key, JSONObject().put("pattern", rule.pattern).put("reverse", rule.reverse))
        }
    }.toString()

    val state: StateFlow<GlyphSettingsState> = store.data
        .map<Preferences, GlyphSettingsState> { GlyphSettingsState.Ready(decode(it), it[Keys.introVersion] ?: 0) }
        .retryWhen { cause, _ ->
            if (cause !is IOException) return@retryWhen false
            Log.w("GlyphSettings", "Unable to read settings", cause)
            emit(GlyphSettingsState.Unavailable)
            delay(1_000)
            true
        }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, GlyphSettingsState.Loading)

    /** UI writes survive Activity destruction and are processed in submission order. */
    private val writes = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private val pendingTiles = SavedGlyphTileWrites()
    val pendingTileWrites = pendingTiles.state

    init {
        scope.launch {
            for (write in writes) {
                try {
                    write()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    onWriteFailure(e)
                }
            }
        }
    }

    fun submit(transform: (GlyphSettings) -> GlyphSettings) {
        check(writes.trySend { update(transform) }.isSuccess) { "Glyph settings writer is unavailable" }
    }

    /** Written on its own; no Glyph setting changes with it, and settings writes leave it alone. */
    fun completeIntro(version: Int) {
        check(writes.trySend { store.edit { it[Keys.introVersion] = version } }.isSuccess) {
            "Glyph settings writer is unavailable"
        }
    }

    /** One outstanding tap per durable tile. A tap never rewrites unrelated preferences. */
    fun toggleTile(tile: SavedGlyphTile): Boolean {
        if (state.value == GlyphSettingsState.Unavailable) {
            return false
        }
        if (!pendingTiles.tryBegin(tile)) {
            return false
        }
        val accepted = writes.trySend {
            try {
                store.edit { prefs ->
                    when (tile) {
                        SavedGlyphTile.MASTER -> prefs[Keys.enabled] = !(prefs[Keys.enabled] ?: true)
                        SavedGlyphTile.FLIP -> prefs[Keys.flip] = !(prefs[Keys.flip] ?: false)
                    }
                }
            } finally {
                pendingTiles.finish(tile)
            }
        }.isSuccess
        if (!accepted) pendingTiles.finish(tile)
        return accepted
    }

    /** Atomic read-modify-write; never overwrite unrelated settings with a stale UI snapshot. */
    suspend fun update(transform: (GlyphSettings) -> GlyphSettings) {
        store.edit { prefs ->
            val next = transform(decode(prefs))
            prefs[Keys.schedule] = next.schedule.enabled
            prefs[Keys.start] = next.schedule.start
            prefs[Keys.end] = next.schedule.end
            prefs[Keys.days] = next.schedule.days
            prefs[Keys.enabled] = next.enabled
            prefs[Keys.brightness] = next.brightnessLevel
            prefs[Keys.batterySaver] = next.batterySaver
            prefs[Keys.flip] = next.flipToGlyphEnabled
            prefs[Keys.flipAnimation] = next.flipAnimationEnabled
            prefs[Keys.flipPattern] = next.flipPattern
            prefs[Keys.flipRinger] = next.flipRingerMode.name
            prefs[Keys.callEnabled] = next.callEnabled
            prefs[Keys.callPattern] = next.callPattern
            prefs[Keys.callReversed] = next.callReversed
            prefs[Keys.callSync] = next.callSync
            prefs[Keys.appCalls] = encodeAppCalls(next.appCalls)
            prefs[Keys.contactCalls] = encodeContactCalls(next.contactCalls)
            prefs[Keys.notificationEnabled] = next.notificationEnabled
            prefs[Keys.notificationSync] = next.notificationSync
            prefs[Keys.notificationReversed] = next.notificationReversed
            prefs[Keys.notificationApps] = encodeNotificationApps(next.notificationApps)
            prefs[Keys.notificationChannels] = encodeNotificationChannels(next.notificationChannels)
            prefs[Keys.notificationPattern] = next.notificationPattern
            prefs[Keys.essentialRules] = encodeEssentialRules(next.essentialRules)
            prefs[Keys.essentialTimeout] = next.essentialTimeout.name
            prefs[Keys.charging] = next.chargingEnabled
            prefs[Keys.chargingShake] = next.chargingShakeEnabled
            prefs[Keys.strip] = next.chargingStrip.name
            prefs[Keys.chargingDirection] = next.chargingDirection.name
            prefs[Keys.progressStrip] = next.progressStrip.name
            prefs[Keys.progressDirection] = next.progressDirection.name
            prefs[Keys.progress] = next.progressEnabled
            prefs[Keys.mediaProgress] = next.mediaProgressEnabled
            prefs[Keys.mediaProgressApps] = next.mediaProgressApps.toSet()
            MusicVisualizationPreferences.write(prefs, next.musicVisualizerEnabled, next.musicVisualizerMode, next.musicAnimationStyle)
            prefs[Keys.volume] = next.volumeIndicatorEnabled
            VolumeIndicatorPreferences.write(prefs, next.volumeIndicatorStyle)
        }
    }

    companion object {
        @Volatile private var instance: GlyphSettingsRepository? = null

        fun get(context: Context): GlyphSettingsRepository = instance ?: synchronized(this) {
            instance ?: run {
                val app = context.applicationContext
                GlyphSettingsRepository(
                    app.glyphDataStore,
                    CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
                    onWriteFailure = { error ->
                        Log.e("GlyphSettings", "Unable to save settings", error)
                        Toast.makeText(app, "Unable to save Glyph settings", Toast.LENGTH_SHORT).show()
                    },
                ).also { instance = it }
            }
        }
    }
}
