package dev.sam.asteroidsparts.features.glyph.calls

import android.content.Context
import android.content.Intent
import android.telecom.TelecomManager
import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class InstalledCallingApp(val packageName: String, val label: String)

internal object InstalledCallingApps {
    val suggested = setOf("com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger",
        "org.telegram.messenger.web", "org.thoughtcrime.securesms", "com.discord", "com.viber.voip",
        "com.facebook.orca", "com.microsoft.teams", "com.google.android.apps.tachyon")

    suspend fun list(context: Context): List<InstalledCallingApp> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val dialer = context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == context.packageName || pkg == dialer || pkg == "com.android.dialer" ||
                    pkg == "com.google.android.dialer") return@mapNotNull null
                InstalledCallingApp(pkg, runCatching { pm.getApplicationLabel(info.activityInfo.applicationInfo).toString() }.getOrDefault(pkg))
            }.distinctBy { it.packageName }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
    }
}
