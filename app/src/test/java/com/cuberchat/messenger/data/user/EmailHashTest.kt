package com.cuberchat.messenger.data.user

import org.junit.Assert.assertEquals
import org.junit.Test

class EmailHashTest {
    @Test
    fun `email hash is lower-case hex sha256 as firestore rules compute it`() {
        // printf 'alice@example.com' | sha256sum
        assertEquals(
            "ff8d9819fc0e12bf0d24892e45987e249a28dce836a85cad60e28eaaa8c6d976",
            emailHash("alice@example.com"),
        )
    }
}
