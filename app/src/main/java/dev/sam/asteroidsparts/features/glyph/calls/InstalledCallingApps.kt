package dev.sam.asteroidsparts.features.glyph.calls

import android.content.Context
import android.content.Intent
import android.telecom.TelecomManager
import android.os.SystemClock
import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class InstalledCallingApp(val packageName: String, val label: String)

internal object InstalledCallingApps {
    val suggested = setOf("com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger",
        "org.telegram.messenger.web", "org.thoughtcrime.securesms", "com.discord", "com.viber.voip",
        "com.facebook.orca", "com.microsoft.teams", "com.google.android.apps.tachyon")

    private const val CACHE_TTL_MS = 30_000L
    private data class Snapshot(val locale: String, val loadedAt: Long, val apps: List<InstalledCallingApp>)
    @Volatile private var snapshot: Snapshot? = null
    private val scanLock = Mutex()

    fun cached(context: Context): List<InstalledCallingApp>? {
        val locale = context.resources.configuration.locales.toLanguageTags()
        return snapshot?.takeIf {
            it.locale == locale && SystemClock.elapsedRealtime() - it.loadedAt < CACHE_TTL_MS
        }?.apps
    }

    suspend fun list(context: Context): List<InstalledCallingApp> = withContext(Dispatchers.IO) {
        scanLock.withLock {
            cached(context) ?: scan(context).also {
                snapshot = Snapshot(context.resources.configuration.locales.toLanguageTags(),
                    SystemClock.elapsedRealtime(), it)
            }
        }
    }

    private fun scan(context: Context): List<InstalledCallingApp> {
        val pm = context.packageManager
        val dialer = context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
            .distinctBy { it.activityInfo?.packageName }
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == context.packageName || pkg == dialer || pkg == "com.android.dialer" ||
                    pkg == "com.google.android.dialer") return@mapNotNull null
                InstalledCallingApp(pkg, runCatching { pm.getApplicationLabel(info.activityInfo.applicationInfo).toString() }.getOrDefault(pkg))
            }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
    }
}
