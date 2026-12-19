/*
 * SPDX-License-Identifier: Apache-2.0
 */

package dev.sam.assistkey;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Lets the app run at most one system action per physical key release, for a short time.
 * Plain Java, so the app's JVM tests cover it.
 */
final class KeyPressGrant {
    private static final long NONE = Long.MIN_VALUE;

    private final long mValidMs;
    private final AtomicLong mExpiresAt = new AtomicLong(NONE);

    KeyPressGrant(long validMs) {
        mValidMs = validMs;
    }

    /** A newer release replaces the previous grant. Grants never add up. */
    void allow(long nowMs) {
        mExpiresAt.set(nowMs + mValidMs);
    }

    /** Uses up the grant, also when it already expired. */
    boolean take(long nowMs) {
        long expiresAt = mExpiresAt.getAndSet(NONE);
        return expiresAt != NONE && nowMs <= expiresAt;
    }

    void revoke() {
        mExpiresAt.set(NONE);
    }
}
