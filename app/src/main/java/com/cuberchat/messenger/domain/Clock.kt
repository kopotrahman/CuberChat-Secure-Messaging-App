package com.cuberchat.messenger.domain

import javax.inject.Inject

/** Wall-clock time in epoch milliseconds. Injected so expiry and backoff logic can be tested with a fake. */
fun interface Clock {
    fun now(): Long
}

class SystemClock @Inject constructor() : Clock {
    override fun now(): Long = System.currentTimeMillis()
}
