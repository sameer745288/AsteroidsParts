package dev.sam.asteroidsparts.features.actions

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionDispatcherTest {
    @Test fun noAssignmentDoesNotInspectPolicyOrPrepareWork() = runBlocking {
        val backend = Backend()
        assertEquals(ActionResult.NoAction, backend.dispatcher.dispatch(ActionSpec.None) { false })
        assertEquals(0, backend.environmentReads)
        assertTrue(backend.preparations.isEmpty())
    }

    @Test fun publicActionsRouteAsTypedCommandsAndPreserveLauncherAlias() = runBlocking {
        val backend = Backend()
        val cases = listOf(
            LAUNCH to ActionCommand.Launch(COMPONENT),
            function(BuiltInFunction.OPEN_CAMERA) to ActionCommand.OpenCamera,
            function(BuiltInFunction.REAR_FLASHLIGHT) to ActionCommand.RearFlashlight,
            function(BuiltInFunction.GLYPH_TORCH) to ActionCommand.GlyphTorch,
            function(BuiltInFunction.MEDIA_PLAY_PAUSE) to ActionCommand.Media(MediaAction.PLAY_PAUSE),
            function(BuiltInFunction.MEDIA_NEXT) to ActionCommand.Media(MediaAction.NEXT),
            function(BuiltInFunction.MEDIA_PREVIOUS) to ActionCommand.Media(MediaAction.PREVIOUS),
            function(BuiltInFunction.RINGER_NORMAL) to ActionCommand.Ringer(RingerAction.NORMAL),
            function(BuiltInFunction.RINGER_VIBRATE) to ActionCommand.Ringer(RingerAction.VIBRATE),
            function(BuiltInFunction.RINGER_SILENT) to ActionCommand.Ringer(RingerAction.SILENT),
            function(BuiltInFunction.RINGER_CYCLE) to ActionCommand.Ringer(RingerAction.CYCLE),
        )
        cases.forEach { (action, _) -> assertEquals(ActionResult.Requested, backend.dispatcher.dispatch(action) { true }) }
        assertEquals(cases.map { it.second }, backend.preparations)
        assertEquals(backend.preparations, backend.requests)
    }

    @Test fun systemActionsNeedTheRomRoute() = runBlocking {
        val backend = Backend()
        for ((action, _) in SYSTEM) {
            assertEquals(refused(ActionRefusal.REQUIRES_ROM), backend.dispatcher.dispatch(action) { true })
        }
        assertTrue(backend.preparations.isEmpty())

        backend.state = ROM
        for ((action, _) in SYSTEM) assertEquals(ActionResult.Requested, backend.dispatcher.dispatch(action) { true })
        assertEquals(SYSTEM.map { ActionCommand.System(it.second) }, backend.requests)
    }

    @Test fun theRomOpensAppsWalletAndCameraFromTheLockScreenAndNothingElse() = runBlocking {
        val opens = listOf(LAUNCH, function(BuiltInFunction.OPEN_CAMERA), function(BuiltInFunction.OPEN_WALLET))
        val others = SYSTEM.map { it.first } - opens.toSet() + function(BuiltInFunction.RINGER_CYCLE)
        val backend = Backend()
        backend.state = ROM
        for (action in opens + others) assertEquals(ActionResult.Requested, backend.dispatcher.dispatch(action) { true })
        for ((environment, reason) in RESTRICTED) {
            backend.state = environment.copy(foregroundLaunchAllowed = false, systemActionsAvailable = true)
            for (action in opens) assertEquals(ActionResult.Requested, backend.dispatcher.dispatch(action) { true })
            for (action in others) assertEquals(refused(reason), backend.dispatcher.dispatch(action) { true })
        }
        backend.requests.clear()
        backend.state = ROM.copy(userAvailable = false)
        for (action in opens + others) {
            assertEquals(refused(ActionRefusal.USER_UNAVAILABLE), backend.dispatcher.dispatch(action) { true })
        }
        assertTrue(backend.requests.isEmpty())
    }

    @Test fun losingTheRomRouteDuringPreparationStopsTheAction() = runBlocking {
        for ((action, reason) in listOf(LAUNCH to ActionRefusal.FOREGROUND_REQUIRED,
            function(BuiltInFunction.HOME) to ActionRefusal.REQUIRES_ROM)) {
            val backend = Backend()
            backend.state = ROM
            backend.onPrepare = { command ->
                backend.state = ROM.copy(systemActionsAvailable = false)
                backend.recordRequest(command)
            }
            assertEquals(refused(reason), backend.dispatcher.dispatch(action) { true })
            assertTrue(backend.requests.isEmpty())
        }
    }

    @Test fun everyFunctionHasItsOwnCommand() {
        val commands = BuiltInFunction.entries.map { it.command() }
        assertEquals(commands.size, commands.distinct().size)
    }

    @Test fun lockedSleepingOrBackgroundLaunchIsRefusedBeforePreparation() = runBlocking {
        val backend = Backend()
        val cases = listOf(
            ACTIVE.copy(userAvailable = false) to ActionRefusal.USER_UNAVAILABLE,
            ACTIVE.copy(displayInteractive = false) to ActionRefusal.DISPLAY_ASLEEP,
            ACTIVE.copy(keyguardShowing = true) to ActionRefusal.KEYGUARD,
            ACTIVE.copy(foregroundLaunchAllowed = false) to ActionRefusal.FOREGROUND_REQUIRED,
        )
        for ((environment, reason) in cases) {
            backend.state = environment
            assertEquals(refused(reason), backend.dispatcher.dispatch(LAUNCH) { true })
        }
        assertTrue(backend.preparations.isEmpty())
        assertEquals(ActionResult.Requested, backend.dispatcher.dispatch(MEDIA) { true })
    }

    @Test fun cameraRequiresAForegroundUnlockedAwakeActivity() = runBlocking {
        val backend = Backend()
        val action = function(BuiltInFunction.OPEN_CAMERA)
        for ((environment, reason) in RESTRICTED + (ACTIVE.copy(foregroundLaunchAllowed = false) to
            ActionRefusal.FOREGROUND_REQUIRED)) {
            backend.state = environment
            assertEquals(refused(reason), backend.dispatcher.dispatch(action) { true })
        }
        assertTrue(backend.requests.isEmpty())
        backend.state = ACTIVE
        assertEquals(ActionResult.Requested, backend.dispatcher.dispatch(action) { true })
        assertEquals(listOf(ActionCommand.OpenCamera), backend.requests)
    }

    @Test fun torchAndMediaRemainAvailableWhileLockedOrAsleep() = runBlocking {
        val actions = listOf(
            BuiltInFunction.REAR_FLASHLIGHT, BuiltInFunction.GLYPH_TORCH, BuiltInFunction.MEDIA_PLAY_PAUSE,
            BuiltInFunction.MEDIA_NEXT, BuiltInFunction.MEDIA_PREVIOUS,
        )
        for (environment in RESTRICTED.map { it.first }) {
            val backend = Backend()
            backend.state = environment
            for (action in actions) {
                assertEquals(ActionResult.Requested, backend.dispatcher.dispatch(function(action)) { true })
            }
            assertEquals(actions.size, backend.requests.size)

            backend.state = environment.copy(userAvailable = false)
            for (action in actions) {
                assertEquals(refused(ActionRefusal.USER_UNAVAILABLE), backend.dispatcher.dispatch(function(action)) { true })
            }
            assertEquals(actions.size, backend.requests.size)
        }
    }

    @Test fun ringerChangesRequireAnUnlockedAwakeDisplay() = runBlocking {
        val backend = Backend()
        for ((environment, reason) in RESTRICTED) {
            backend.state = environment
            for (action in listOf(
                BuiltInFunction.RINGER_NORMAL, BuiltInFunction.RINGER_VIBRATE, BuiltInFunction.RINGER_SILENT,
                BuiltInFunction.RINGER_CYCLE,
            )) {
                assertEquals(refused(reason), backend.dispatcher.dispatch(function(action)) { true })
            }
        }
        assertTrue(backend.preparations.isEmpty())
    }

    @Test fun lockingDuringPreparationStopsRingerButNotFlashlight() = runBlocking {
        for ((environment, reason) in RESTRICTED) {
            for ((action, expected) in listOf(
                function(BuiltInFunction.RINGER_SILENT) to refused(reason),
                FLASH to ActionResult.Requested,
            )) {
                val backend = Backend()
                backend.onPrepare = { command ->
                    backend.state = environment
                    backend.recordRequest(command)
                }
                assertEquals(expected, backend.dispatcher.dispatch(action) { true })
                assertEquals(if (expected == ActionResult.Requested) 1 else 0, backend.requests.size)
            }
        }
    }

    @Test fun unavailableComponentOrFlashHasNoRequest() = runBlocking {
        val backend = Backend()
        backend.onPrepare = { PreparedAction.Refused(ActionRefusal.APP_UNAVAILABLE) }
        assertEquals(refused(ActionRefusal.APP_UNAVAILABLE), backend.dispatcher.dispatch(LAUNCH) { true })
        backend.onPrepare = { PreparedAction.Refused(ActionRefusal.FLASH_UNAVAILABLE) }
        assertEquals(refused(ActionRefusal.FLASH_UNAVAILABLE), backend.dispatcher.dispatch(FLASH) { true })
        assertTrue(backend.requests.isEmpty())
    }

    @Test fun changedSessionDuringPreparationPreventsTheRequest() = runBlocking {
        val backend = Backend()
        var current = true
        backend.onPrepare = { command ->
            current = false
            backend.recordRequest(command)
        }
        assertEquals(refused(ActionRefusal.STALE_REQUEST), backend.dispatcher.dispatch(LAUNCH) { current })
        assertTrue(backend.requests.isEmpty())
        assertEquals(refused(ActionRefusal.STALE_REQUEST), backend.dispatcher.dispatch(FLASH) { false })
        assertEquals(listOf(ActionCommand.Launch(COMPONENT)), backend.preparations)
    }

    @Test fun keyguardAndForegroundAreRecheckedAfterPreparation() = runBlocking {
        for ((environment, refusal) in listOf(
            ACTIVE.copy(keyguardShowing = true) to ActionRefusal.KEYGUARD,
            ACTIVE.copy(foregroundLaunchAllowed = false) to ActionRefusal.FOREGROUND_REQUIRED,
            ACTIVE.copy(userAvailable = false) to ActionRefusal.USER_UNAVAILABLE,
        )) {
            val backend = Backend()
            backend.onPrepare = { command ->
                backend.state = environment
                backend.recordRequest(command)
            }
            assertEquals(refused(refusal), backend.dispatcher.dispatch(LAUNCH) { true })
            assertTrue(backend.requests.isEmpty())
        }
    }

    @Test fun overlappingActionIsRefusedInsteadOfReplayedAfterBusyWork() = runBlocking {
        val backend = Backend()
        val entered = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        backend.onPrepare = { command ->
            entered.complete(Unit)
            resume.await()
            backend.recordRequest(command)
        }
        val first = async { backend.dispatcher.dispatch(FLASH) { true } }
        entered.await()
        assertEquals(refused(ActionRefusal.BUSY), backend.dispatcher.dispatch(MEDIA) { true })
        resume.complete(Unit)
        assertEquals(ActionResult.Requested, first.await())
        assertEquals(listOf(ActionCommand.RearFlashlight), backend.requests)
    }

    @Test fun cancellationPropagatesAndReleasesTheDispatcherWithoutExecuting() = runBlocking {
        val backend = Backend()
        val entered = CompletableDeferred<Unit>()
        val suspended = CompletableDeferred<Unit>()
        backend.onPrepare = { command ->
            entered.complete(Unit)
            suspended.await()
            backend.recordRequest(command)
        }
        val first = async { backend.dispatcher.dispatch(FLASH) { true } }
        entered.await()
        first.cancelAndJoin()
        assertTrue(runCatching { first.await() }.exceptionOrNull() is CancellationException)
        assertTrue(backend.requests.isEmpty())
        backend.onPrepare = backend::recordRequest
        assertEquals(ActionResult.Requested, backend.dispatcher.dispatch(MEDIA) { true })
    }

    @Test fun permissionDenialAndServiceFailureAreTypedAndAllowAnotherAction() = runBlocking {
        val backend = Backend()
        backend.onPrepare = { throw SecurityException() }
        assertEquals(refused(ActionRefusal.PERMISSION_DENIED), backend.dispatcher.dispatch(FLASH) { true })
        backend.onPrepare = { PreparedAction.Ready { throw SecurityException() } }
        assertEquals(refused(ActionRefusal.PERMISSION_DENIED), backend.dispatcher.dispatch(FLASH) { true })
        backend.onPrepare = { PreparedAction.Ready { error("service failure") } }
        assertEquals(ActionResult.Failed, backend.dispatcher.dispatch(FLASH) { true })
        backend.onPrepare = { PreparedAction.Ready { ActionResult.AlreadySet } }
        assertEquals(ActionResult.AlreadySet, backend.dispatcher.dispatch(MEDIA) { true })
    }

    private class Backend : ActionBackend {
        val dispatcher = ActionDispatcher(this, Dispatchers.Unconfined)
        var state = ACTIVE
        var environmentReads = 0
        val preparations = mutableListOf<ActionCommand>()
        val requests = mutableListOf<ActionCommand>()
        var onPrepare: suspend (ActionCommand) -> PreparedAction = ::recordRequest

        override fun environment(): ActionEnvironment {
            environmentReads++
            return state
        }

        override suspend fun prepare(command: ActionCommand): PreparedAction {
            preparations += command
            return onPrepare(command)
        }

        fun recordRequest(command: ActionCommand) = PreparedAction.Ready {
            requests += command
            ActionResult.Requested
        }
    }

    private companion object {
        val ACTIVE = ActionEnvironment(true, true, false, true)
        val ROM = ACTIVE.copy(foregroundLaunchAllowed = false, systemActionsAvailable = true)
        val SYSTEM = listOf(
            BuiltInFunction.OPEN_WALLET to SystemAction.WALLET,
            BuiltInFunction.DIGITAL_ASSISTANT to SystemAction.ASSISTANT,
            BuiltInFunction.SCREENSHOT to SystemAction.SCREENSHOT,
            BuiltInFunction.HOME to SystemAction.HOME,
            BuiltInFunction.BACK to SystemAction.BACK,
            BuiltInFunction.RECENTS to SystemAction.RECENTS,
            BuiltInFunction.NOTIFICATION_SHADE to SystemAction.NOTIFICATIONS,
        ).map { (function, action) -> function(function) to action }
        val RESTRICTED = listOf(
            ACTIVE.copy(keyguardShowing = true) to ActionRefusal.KEYGUARD,
            ACTIVE.copy(displayInteractive = false) to ActionRefusal.DISPLAY_ASLEEP,
            ACTIVE.copy(displayInteractive = false, keyguardShowing = true) to ActionRefusal.DISPLAY_ASLEEP,
        )
        val COMPONENT = LauncherComponent("dev.example", "dev.example.ShortcutAlias")
        val LAUNCH = ActionSpec.LaunchApp(COMPONENT)
        val FLASH = function(BuiltInFunction.REAR_FLASHLIGHT)
        val MEDIA = function(BuiltInFunction.MEDIA_PLAY_PAUSE)

        fun function(value: BuiltInFunction) = ActionSpec.Function(value)
        fun refused(reason: ActionRefusal) = ActionResult.Refused(reason)
    }
}
