package dev.sam.asteroidsparts.features.glyph.controller

import dev.sam.asteroidsparts.features.glyph.hardware.GlyphFrame
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import org.junit.Test

class GlyphPreviewAudioIsolationTest {
    private val music = GlyphPersistentSource.MUSIC_VISUALIZATION
    private val essential = GlyphPersistentSource.ESSENTIAL_NOTIFICATIONS

    @Test fun previewAudioDiscardsMusicButDoesNotSuppressEssentialOutput() = runBlocking {
        withTimeout(5_000) {
            val coordinator = GlyphPlaybackCoordinator(MutableStateFlow(GlyphRuntimePolicy.Allowed(3)))
            val events = Channel<String>(Channel.UNLIMITED)
            val output = launch {
                coordinator.maintainPersistentOutput({ throw it }) { frames ->
                    try { frames.collect { events.trySend("${it.source}:${it.frame.copyChannels()[0]}") } }
                    finally { events.trySend("clear") }
                }
            }
            try {
                coordinator.setPersistentFrame(music, GlyphFrame.uniform(100))
                check(events.receive() == "$music:100")
                val epoch = coordinator.musicPresentationEpoch
                coordinator.withPreviewAudio {
                    check(!coordinator.canPresent(music))
                    check(coordinator.musicPresentationEpoch > epoch)
                    check(events.receive() == "clear")
                    coordinator.setPersistentFrame(music, GlyphFrame.uniform(200))
                    coordinator.setPersistentFrame(essential, GlyphFrame.uniform(300))
                    check(events.receive() == "$essential:300")
                    coordinator.setPersistentFrame(essential, null)
                    check(events.receive() == "clear")
                }
                check(coordinator.canPresent(music))
                check(withTimeoutOrNull(80) { events.receive() } == null)
                coordinator.setPersistentFrame(music, GlyphFrame.uniform(400))
                check(events.receive() == "$music:400")
            } finally { output.cancelAndJoin() }
        }
        Unit
    }

    @Test fun visualOnlyAudioStillBlocksMusicWhenRuntimePolicyReopens() = runBlocking {
        val policy = MutableStateFlow<GlyphRuntimePolicy>(GlyphRuntimePolicy.Blocked.MASTER_DISABLED)
        val coordinator = GlyphPlaybackCoordinator(policy)
        coordinator.withPreviewAudio {
            policy.value = GlyphRuntimePolicy.Allowed(3)
            check(!coordinator.canPresent(music))
            check(coordinator.canPresent(essential))
        }
        check(coordinator.canPresent(music))
    }

    @Test fun cancellationReleasesOnlyPreviewAudioSuppression() = runBlocking {
        val coordinator = GlyphPlaybackCoordinator(MutableStateFlow(GlyphRuntimePolicy.Allowed(3)))
        val started = CompletableDeferred<Unit>()
        val before = coordinator.musicPresentationEpoch
        val job = launch { coordinator.withPreviewAudio { started.complete(Unit); awaitCancellation() } }
        started.await()
        check(!coordinator.canPresent(music))
        job.cancelAndJoin()
        check(coordinator.canPresent(music))
        check(coordinator.musicPresentationEpoch >= before + 2)
    }
}
