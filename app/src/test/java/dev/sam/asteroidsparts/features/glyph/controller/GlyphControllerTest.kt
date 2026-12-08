package dev.sam.asteroidsparts.features.glyph.controller

import org.junit.Test

class GlyphControllerTest {
    @Test fun effectivePolicy() = GlyphControllerChecks.policy()
    @Test fun blocksRequestsAndUsesSavedBrightness() = GlyphControllerChecks.blockedAndBrightness()
    @Test fun cancelsWhenEffectivePolicyChanges() = GlyphControllerChecks.policyChangesStopPlayback()
    @Test fun queuedRequestsRespectPolicyAndCleanup() = GlyphControllerChecks.queuedRequestsRecheckPolicy()
    @Test fun releasesOwnershipAfterCancellationAndFailure() = GlyphControllerChecks.cancellationAndFailureReleaseOwner()
}
