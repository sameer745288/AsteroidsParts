package dev.sam.asteroidsparts.features.assist

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.sam.asteroidsparts.features.actions.ActionSpec
import dev.sam.asteroidsparts.features.actions.apps.launcherAppCatalog
import dev.sam.asteroidsparts.features.assist.data.AssistSettings
import dev.sam.asteroidsparts.features.assist.data.AssistSettingsRepository
import dev.sam.asteroidsparts.features.assist.data.AssistSettingsState
import dev.sam.asteroidsparts.features.assist.gesture.AssistPressGesture
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Raise this only when everyone should see the Assist Key tour again. */
internal const val ASSIST_TOUR_VERSION = 1

internal class AssistSettingsModel(application: Application) : AndroidViewModel(application) {
    private companion object {
        // All Assist windows edit the same DataStore, even during activity handoff.
        val master = AssistMasterSwitch()
    }

    private val repository = AssistSettingsRepository.get(application)
    val editor = AssistSettingsEditor(repository, viewModelScope, master)
    val settings = editor.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), AssistSettingsState.Loading)
    /** Null until the settings screen or the tour can be shown without a placeholder. */
    val needsTour = combine(repository.tourVersion, editor.settings) { version, _ ->
        version != null && version < ASSIST_TOUR_VERSION
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(), null)
    val launcherApps by lazy { launcherAppCatalog(application, viewModelScope) }
}

internal enum class AssistWriteState { Idle, Saving, Failed }

/** Main-thread confined. One transaction in flight and at most one newer intent. */
internal class AssistMasterSwitch {
    // Identity matters even for an on/off/on sequence.
    private class Request(val preview: AssistSettings, val onFailure: () -> Unit)
    private val pending = MutableStateFlow<Request?>(null)

    // Hold the preview until a fresh DataStore read after the last transaction. A lagging
    // emission from an earlier edit must never briefly put the thumb back.
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(repository: AssistSettingsRepository) = pending.flatMapLatest { request ->
        if (request == null) repository.state.filter { it != AssistSettingsState.Loading }
        else flowOf(AssistSettingsState.Ready(request.preview))
    }

    fun toggle(
        displayed: AssistSettings,
        repository: AssistSettingsRepository,
        scope: CoroutineScope,
        onFailure: () -> Unit,
    ) {
        val previous = pending.value
        val enabled = previous?.preview?.enabled ?: displayed.enabled
        pending.value = Request(displayed.copy(enabled = !enabled), onFailure)
        if (previous != null) return

        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            // Finish the bounded set of accepted edits even when the activity closes.
            withContext(NonCancellable) {
                while (true) {
                    val request = pending.value ?: break
                    val failed = try {
                        repository.setEnabled(request.preview.enabled)
                        false
                    } catch (_: IOException) {
                        true
                    }
                    if (pending.compareAndSet(request, null)) {
                        if (failed) request.onFailure()
                        break
                    }
                }
            }
        }
    }
}

internal class AssistSettingsEditor(
    private val repository: AssistSettingsRepository,
    private val scope: CoroutineScope,
    private val master: AssistMasterSwitch = AssistMasterSwitch(),
) {
    val settings = master.observe(repository)
    private val errors = Channel<Unit>(Channel.CONFLATED)
    val failures = errors.receiveAsFlow()

    fun toggleMaster(displayed: AssistSettings) {
        master.toggle(displayed, repository, scope) { errors.trySend(Unit) }
    }

    fun setPocketDetection(enabled: Boolean) = saveOption { setPocketDetection(enabled) }
    fun setScreenOffAllowed(allowed: Boolean) = saveOption { setScreenOffAllowed(allowed) }
    fun setHapticFeedback(enabled: Boolean) = saveOption { setHapticFeedback(enabled) }

    fun completeTour(version: Int) = saveOption { completeTour(version) }

    // The switch follows the stored value. DataStore applies rapid changes in order.
    private fun saveOption(write: suspend AssistSettingsRepository.() -> Unit) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable) {
                try {
                    repository.write()
                } catch (_: IOException) {
                    errors.trySend(Unit)
                }
            }
        }
    }

    private val writeState = MutableStateFlow(AssistWriteState.Idle)
    val state = writeState.asStateFlow()

    // Gesture assignments remain non-optimistic and targeted to one field.
    fun assign(gesture: AssistPressGesture, action: ActionSpec) {
        val previous = writeState.value
        if (previous == AssistWriteState.Saving ||
            !writeState.compareAndSet(previous, AssistWriteState.Saving)
        ) return
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            // Once tapped, finish this single transaction even if the picker immediately closes.
            withContext(NonCancellable) {
                writeState.value = try {
                    repository.setAction(gesture, action)
                    AssistWriteState.Idle
                } catch (_: IOException) {
                    errors.trySend(Unit)
                    AssistWriteState.Failed
                }
            }
        }
    }
}
