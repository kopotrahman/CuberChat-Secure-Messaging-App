package com.cuberchat.messenger.data.auth

import com.cuberchat.messenger.data.relay.RelayException
import com.cuberchat.messenger.domain.model.DomainError
import java.io.IOException
import org.junit.Assert.assertTrue
import org.junit.Test

class ResetErrorMappingTest {
    @Test
    fun `relay errors map to explainable failures`() {
        assertTrue(RelayException(400, "invalid_code").toResetError() is DomainError.InvalidResetCode)
        assertTrue(RelayException(400, "weak_password").toResetError() is DomainError.WeakPassword)
        assertTrue(RelayException(429, "rate_limited").toResetError() is DomainError.TooManyRequests)
        assertTrue(RelayException(503, "reset_not_configured").toResetError() is DomainError.ServiceUnavailable)
        assertTrue(RelayException(502, null).toResetError() is DomainError.Unknown)
        assertTrue(IOException("offline").toResetError() is DomainError.Network)
    }
}
