package com.deadshot.ai.core.execution

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Atomic admission gate for user-initiated chat requests.
 *
 * The UI launches requests lazily so that the Job can be installed before it starts.
 * A separate atomic gate is therefore required: a StateFlow busy flag set inside the
 * lazy coroutine is not an admission lock and can allow two rapid taps to race.
 */
class ChatSendAdmissionGate {
    private val admitted = AtomicBoolean(false)

    fun tryAcquire(): Boolean = admitted.compareAndSet(false, true)

    /** Idempotent so teardown can safely release after cancellation/error paths. */
    fun release() {
        admitted.set(false)
    }
}
