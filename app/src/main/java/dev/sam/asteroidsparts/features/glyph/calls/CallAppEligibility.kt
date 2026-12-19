package dev.sam.asteroidsparts.features.glyph.calls

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.telecom.TelecomManager
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.sam.asteroidsparts.features.glyph.notifications.NotificationAppItem
import dev.sam.asteroidsparts.features.glyph.notifications.rememberAppItems
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Which installed apps belong in Calls. The detector ([VoipCallSignal]) reacts to an app's own
 * incoming-call notification, so an app qualifies in one of two ways:
 *
 * - It is on [supported], the maintained list of calling apps. Some of them do not use Telecom.
 * - It registered a self-managed calling account with Android. Such an app rings with its own
 *   notification. Accounts whose calls ring in the phone app are not evidence for this detector.
 *
 * Being launchable, posting notifications, handling dial links, holding the microphone or
 * contacts permission, its name or an existing saved rule is never enough. A calling app that is
 * not on the list and has no calling account is left out. So is any unlisted app while the Phone
 * permission is missing, because Android then does not reveal calling accounts.
 */
internal object CallAppEligibility {
    val supported = setOf(
        "com.whatsapp", // WhatsApp, voice and video
        "com.whatsapp.w4b", // WhatsApp Business, voice and video
        "org.telegram.messenger", // Telegram, voice and video
        "org.telegram.messenger.web", // Telegram from telegram.org, voice and video
        "org.thoughtcrime.securesms", // Signal, voice and video
        "com.discord", // Discord, direct voice and video calls
        "com.viber.voip", // Viber, voice and video
        "com.facebook.orca", // Messenger, voice and video
        "com.microsoft.teams", // Teams, voice and video
        "com.google.android.apps.tachyon", // Google Meet, direct calls
    )

    fun eligible(packageName: String, callingAccounts: Set<String>): Boolean =
        packageName in supported || packageName in callingAccounts

    /** [inventory] holds only launchable, enabled apps, without the phone app and AsteroidsParts. */
    fun filter(inventory: List<InstalledCallingApp>, callingAccounts: Set<String>): List<InstalledCallingApp> =
        inventory.filter { eligible(it.packageName, callingAccounts) }.distinctBy { it.packageName }

    /** Packages with a self-managed account. Empty without the already declared Phone permission. */
    fun callingAccounts(context: Context): Set<String> = try {
        context.getSystemService(TelecomManager::class.java)?.selfManagedPhoneAccounts.orEmpty()
            .mapTo(mutableSetOf()) { it.componentName.packageName }
    } catch (_: SecurityException) {
        emptySet()
    } catch (error: RuntimeException) {
        Log.w("GlyphVoip", "Unable to read calling accounts", error)
        emptySet()
    }

    /** Always a fresh look at installed apps; an app removed seconds ago must not be offered. */
    suspend fun list(context: Context): List<InstalledCallingApp> = withContext(Dispatchers.IO) {
        filter(InstalledCallingApps.list(context, refresh = true), callingAccounts(context))
    }
}

/** Counts package installs, removals and changes while the caller is on screen. */
@Composable
private fun rememberPackageRevision(): Int {
    val context = LocalContext.current.applicationContext
    var revision by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { revision++ }
        }
        context.registerReceiver(receiver, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }, Context.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    return revision
}

/** Null while loading. Icons are loaded only for the apps that qualify. */
@Composable
internal fun rememberCallApps(): State<List<NotificationAppItem>?> {
    val context = LocalContext.current.applicationContext
    return rememberAppItems(rememberPackageRevision()) { CallAppEligibility.list(context) }
}

internal sealed interface CallAppState {
    data object Loading : CallAppState
    data object Unavailable : CallAppState
    data class Available(val app: InstalledCallingApp) : CallAppState
}

/** The same check for one app's page, so an old or restored page cannot change its rule. */
@Composable
internal fun rememberCallApp(packageName: String): CallAppState {
    val context = LocalContext.current.applicationContext
    val revision = rememberPackageRevision()
    val state by produceState<CallAppState>(CallAppState.Loading, context, packageName, revision) {
        value = CallAppEligibility.list(context).firstOrNull { it.packageName == packageName }
            ?.let(CallAppState::Available) ?: CallAppState.Unavailable
    }
    // produceState keeps the previous value until a new package is checked.
    return (state as? CallAppState.Available)?.takeIf { it.app.packageName != packageName }
        ?.let { CallAppState.Loading } ?: state
}
