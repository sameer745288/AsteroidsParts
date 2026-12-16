package dev.sam.asteroidsparts.features.glyph.runtime

import android.Manifest.permission.*
import android.app.AppOpsManager
import android.app.Service
import android.content.*
import android.content.pm.PackageManager
import android.os.Binder
import dev.sam.asteroidsparts.features.glyph.calls.GlyphCallMonitor
import dev.sam.asteroidsparts.features.glyph.charging.GlyphChargingMonitor
import dev.sam.asteroidsparts.features.glyph.controller.GlyphController
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsRepository
import dev.sam.asteroidsparts.features.glyph.data.GlyphSettingsState
import dev.sam.asteroidsparts.features.glyph.engine.romSupported
import dev.sam.asteroidsparts.features.glyph.engine.withGlyphPreviewHardware
import dev.sam.asteroidsparts.features.glyph.gestures.GlyphFlipMonitor
import dev.sam.asteroidsparts.features.glyph.hardware.GlyphContract
import dev.sam.asteroidsparts.features.glyph.navigation.GlyphActivity
import dev.sam.asteroidsparts.features.glyph.volume.GlyphVolumeMonitor
import kotlinx.coroutines.*

class RomNotificationListener : GlyphEventListener() {
    override val hostVolume = false
    override val available = GlyphRuntimeService.ready
    override fun supported() = GlyphRuntimeService.ready.value && romSupported()
}

class RomMusicService : LiveMusicService() {
    override val diagnostics = false
    override val openActivity = GlyphActivity::class.java
    override fun supported() = GlyphRuntimeService.ready.value && romSupported()
}

/** Bound by the product's foreground-user lifecycle, never started from a boot receiver. */
class GlyphRuntimeService : Service() {
    private val binding = RuntimeBindingScope(::MainScope)
    private var receiverRegistered = false
    private val registry = MonitorRegistry(::startMonitor)
    private val settings by lazy { GlyphSettingsRepository.get(this).state }
    private val ops by lazy { requireNotNull(getSystemService(AppOpsManager::class.java)) }
    private val permissions = AppOpsManager.OnOpChangedListener { op, _ ->
        binding.current?.launch {
            if (op != AppOpsManager.OPSTR_RECORD_AUDIO) registry.remove(Monitor.CALL)
            reconcile()
        }
    }
    private val changes = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (binding.current == null) return
            if (intent.data != null && intent.data?.schemeSpecificPart != GlyphContract.ENGINE) return
            if (intent.action != Intent.ACTION_SCREEN_ON) generation.value++
            refresh()
        }
    }

    override fun onBind(intent: Intent): Binder? {
        val scope = binding.open() ?: return Binder()
        try {
            registerReceiver(changes, IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_FOREGROUND)
                addAction(Intent.ACTION_USER_BACKGROUND)
                addAction(Intent.ACTION_USER_UNLOCKED)
            }, RECEIVER_NOT_EXPORTED)
            receiverRegistered = true
            registerReceiver(changes, IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addDataScheme("package")
            }, RECEIVER_NOT_EXPORTED)
            registerReceiver(changes, IntentFilter("dev.sam.glyphengine.RESET"),
                "dev.sam.glyphengine.CONTROL", null, RECEIVER_EXPORTED)
            for (permission in listOf(READ_PHONE_STATE, READ_CALL_LOG, READ_CONTACTS, RECORD_AUDIO)) {
                AppOpsManager.permissionToOp(permission)?.let { ops.startWatchingMode(it, packageName, permissions) }
            }
            refresh()
            scope.launch { settings.collect { reconcile() } }
            return Binder()
        } catch (denied: SecurityException) {
            stopBinding()
            return null
        }
    }

    private fun refresh() {
        ready.value = romSupported()
        GlyphController.get(this).transportChanged()
        reconcile()
    }

    private fun granted(permission: String): Boolean {
        if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) return false
        val op = AppOpsManager.permissionToOp(permission) ?: return true
        return when (ops.checkOpNoThrow(op, applicationInfo.uid, packageName)) {
            AppOpsManager.MODE_ALLOWED, AppOpsManager.MODE_DEFAULT -> true
            else -> false
        }
    }

    private fun reconcile() {
        if (binding.current == null) return
        val saved = (settings.value as? GlyphSettingsState.Ready)?.settings
        registry.reconcile(monitorPlan(saved, ready.value, granted(READ_PHONE_STATE)))
        if (!ready.value || !granted(RECORD_AUDIO)) stopService(Intent(this, RomMusicService::class.java))
    }

    private fun startMonitor(id: Monitor): AutoCloseable? {
        var cleanup: AutoCloseable? = null
        try {
            when (id) {
                Monitor.CHARGING -> {
                    val monitor = GlyphChargingMonitor(this) { withGlyphPreviewHardware(applicationContext, it) }
                    cleanup = AutoCloseable { monitor.close() }
                    monitor.start()
                }
                Monitor.FLIP -> {
                    val monitor = GlyphFlipMonitor(this) { withGlyphPreviewHardware(applicationContext, it) }
                    cleanup = AutoCloseable { monitor.close() }
                    monitor.start()
                }
                Monitor.CALL -> {
                    val monitor = GlyphCallMonitor(this, identityAllowed = {
                        granted(READ_CALL_LOG) && granted(READ_CONTACTS)
                    }) { withGlyphPreviewHardware(applicationContext, it) }
                    cleanup = AutoCloseable { monitor.close() }
                    if (!monitor.start()) { cleanup.close(); return null }
                }
                Monitor.VOLUME -> {
                    val monitor = GlyphVolumeMonitor(this)
                    cleanup = monitor
                    monitor.connect()
                }
            }
            return cleanup
        } catch (denied: SecurityException) {
            cleanup?.close()
            return null
        }
    }

    // A last unbind can be followed by a new bind on the same Service instance.
    // Do not wait for onDestroy to invalidate playback and remove registrations.
    override fun onUnbind(intent: Intent): Boolean {
        stopBinding()
        return false
    }

    private fun stopBinding() {
        if (!binding.close()) return
        ready.value = false
        generation.value++
        try {
            registry.close()
        } finally {
            try {
                ops.stopWatchingMode(permissions)
            } finally {
                try {
                    if (receiverRegistered) {
                        receiverRegistered = false
                        unregisterReceiver(changes)
                    }
                } finally {
                    stopService(Intent(this, RomMusicService::class.java))
                    GlyphController.get(this).transportChanged()
                }
            }
        }
    }

    override fun onDestroy() {
        try {
            stopBinding()
        } finally {
            super.onDestroy()
        }
    }

    internal companion object {
        val generation = kotlinx.coroutines.flow.MutableStateFlow(0L)
        val ready = kotlinx.coroutines.flow.MutableStateFlow(false)
    }
}
