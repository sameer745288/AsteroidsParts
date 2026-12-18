package dev.sam.asteroidsparts.features.actions.apps

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.res.Resources
import android.graphics.Bitmap
import androidx.core.graphics.drawable.toBitmap
import dev.sam.asteroidsparts.features.actions.LauncherComponent
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow

/** The existing MAIN/LAUNCHER manifest query grants visibility in the app's own Android user. */
internal fun launcherAppCatalog(context: Context, scope: CoroutineScope): LauncherAppCatalog<Bitmap> {
    val app = context.applicationContext
    return LauncherAppCatalog(
        source = AndroidLauncherApps(app),
        scope = scope,
        locale = { app.resources.configuration.locales[0] ?: Locale.getDefault() },
    )
}

private class AndroidLauncherApps(private val context: Context) : LauncherAppSource<Bitmap> {
    private val pm = context.packageManager

    // Published only after a complete discovery pass. Keep the exact resolved alias and
    // its icon metadata, without retaining any Drawable or querying again per row.
    @Volatile private var matches: Map<LauncherComponent, ResolveInfo> = emptyMap()

    override fun changes(): Flow<Unit> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                trySend(Unit)
            }
        }
        val packages = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        val availability = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGES_SUSPENDED)
            addAction(Intent.ACTION_PACKAGES_UNSUSPENDED)
            addAction(Intent.ACTION_EXTERNAL_APPLICATIONS_AVAILABLE)
            addAction(Intent.ACTION_EXTERNAL_APPLICATIONS_UNAVAILABLE)
            addAction(Intent.ACTION_LOCALE_CHANGED)
        }
        context.registerReceiver(receiver, packages, Context.RECEIVER_NOT_EXPORTED)
        try {
            context.registerReceiver(receiver, availability, Context.RECEIVER_NOT_EXPORTED)
            trySend(Unit)
            awaitClose()
        } finally {
            context.unregisterReceiver(receiver)
        }
    }.buffer(Channel.CONFLATED)

    override fun releaseIcons() {
        matches = emptyMap()
    }

    override fun list(): List<LauncherApp> {
        val appLabels = mutableMapOf<String, String>()
        val resolved = mutableMapOf<LauncherComponent, ResolveInfo>()
        val apps = launchableActivities(context).map { match ->
            val activity = match.activityInfo
            val component = LauncherComponent(activity.packageName, activity.name)
            resolved.putIfAbsent(component, match)
            val label = appLabels.getOrPut(component.packageName) {
                activity.applicationInfo.loadLabel(pm).toString().ifBlank { component.packageName }
            }
            val launcherLabel = match.loadLabel(pm).toString().takeIf { it.isNotBlank() && it != label }
            LauncherApp(component, label, launcherLabel)
        }
        matches = resolved
        return apps
    }

    override fun loadIcon(component: LauncherComponent): Bitmap? {
        val match = matches[component] ?: return null
        val size = (48 * context.resources.displayMetrics.density).roundToInt().coerceIn(1, 192)
        return try {
            val drawable = match.loadIcon(pm)
            val (width, height) = launcherIconSize(drawable.intrinsicWidth, drawable.intrinsicHeight, size)
            // Draw the complete drawable so Android applies the adaptive icon mask.
            drawable.toBitmap(width, height, Bitmap.Config.ARGB_8888).also { it.prepareToDraw() }
        } catch (_: Resources.NotFoundException) {
            null
        }
    }

}

internal fun launchableActivities(context: Context, packageName: String? = null): List<ResolveInfo> {
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(packageName)
    // PackageManager applies effective enabled state for the context's user.
    return context.packageManager.queryIntentActivities(launcher, PackageManager.ResolveInfoFlags.of(0L))
        .filter { match ->
            val activity = match.activityInfo ?: return@filter false
            activity.exported &&
                activity.applicationInfo.flags and ApplicationInfo.FLAG_SUSPENDED == 0 &&
                (activity.permission == null ||
                    context.checkSelfPermission(activity.permission) == PackageManager.PERMISSION_GRANTED)
        }
}

internal fun launcherIconSize(width: Int, height: Int, bound: Int): Pair<Int, Int> {
    if (width <= 0 || height <= 0 || width == height) return bound to bound
    val scale = bound.toDouble() / maxOf(width, height)
    return (width * scale).roundToInt().coerceAtLeast(1) to (height * scale).roundToInt().coerceAtLeast(1)
}
