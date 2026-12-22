package com.cuberchat.messenger.domain

import com.cuberchat.messenger.domain.model.ActiveStatus
import com.cuberchat.messenger.domain.model.GeoPoint
import com.cuberchat.messenger.domain.model.Presence
import com.cuberchat.messenger.domain.model.PresencePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PresencePolicyTest {
    private val seen = 1_000_000L

    @Test
    fun `online only while heartbeats keep arriving`() {
        val online = Presence(online = true, lastSeenAt = seen)
        assertEquals(ActiveStatus.Online, PresencePolicy.statusOf(online, seen + PresencePolicy.HEARTBEAT_MS))
        // The phone died or lost its connection: never claim "online" for longer than this.
        assertEquals(ActiveStatus.LastSeen(seen), PresencePolicy.statusOf(online, seen + PresencePolicy.STALE_AFTER_MS))
    }

    @Test
    fun `offline shows the last seen time and hidden shows nothing`() {
        assertEquals(ActiveStatus.LastSeen(seen), PresencePolicy.statusOf(Presence(false, seen), seen + 1))
        assertNull(PresencePolicy.statusOf(null, seen))
    }

    @Test
    fun `locations survive storage and nonsense is refused`() {
        val point = GeoPoint(-33.86882, 151.20929)
        assertEquals(point, GeoPoint.parse(point.encode()))
        listOf("", "1", "a,b", "91,0", "0,181", "NaN,0").forEach { assertNull(it, GeoPoint.parse(it)) }
    }
}
