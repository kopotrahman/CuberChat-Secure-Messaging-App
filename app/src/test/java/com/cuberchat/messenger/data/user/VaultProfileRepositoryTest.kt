package com.cuberchat.messenger.data.user

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.cuberchat.messenger.data.local.AppDatabase
import com.cuberchat.messenger.domain.model.DomainError
import com.cuberchat.messenger.domain.model.UserProfile
import com.cuberchat.messenger.domain.repository.AuthRepository
import com.cuberchat.messenger.domain.repository.UserRepository
import com.cuberchat.messenger.vault.VaultManager
import com.cuberchat.messenger.vault.VaultSession
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class VaultProfileRepositoryTest {

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
        .allowMainThreadQueries().build()
    private val users = mockk<UserRepository>(relaxed = true)
    private val auth = mockk<AuthRepository> {
        every { currentUserIdOrNull() } returns "u1"
        every { currentEmailOrNull() } returns "rina@example.com"
    }

    @After fun tearDown() = db.close()

    private fun repository(isDecoy: Boolean): VaultProfileRepository {
        val open = mockk<VaultSession> {
            every { database } returns db
            every { this@mockk.isDecoy } returns isDecoy
        }
        val vault = mockk<VaultManager> { every { session } returns MutableStateFlow(open) }
        return VaultProfileRepository(vault, auth, users)
    }

    @Test
    fun `real vault publishes edits and shows them`() = runTest {
        val repository = repository(isDecoy = false)
        repository.updateName("  Rina K ")
        repository.updateAbout("Busy")
        repository.updatePhoto("abc")
        coVerify { users.updateDisplayName("u1", "Rina K") }
        assertEquals(UserProfile("u1", "rina@example.com", "Rina K", "Busy", "abc"), repository.observe().first())
        repository.updatePhoto(null)
        assertEquals(null, repository.observe().first()?.photo)
    }

    @Test
    fun `decoy edits never reach the server`() = runTest {
        val repository = repository(isDecoy = true)
        assertEquals("rina", repository.observe().first()?.displayName)
        repository.updateName("Someone")
        repository.updateAbout("Hi")
        repository.updatePhoto("abc")
        assertEquals("Someone", repository.observe().first()?.displayName)
        coVerify(exactly = 0) { users.updateDisplayName(any(), any()) }
        coVerify(exactly = 0) { users.updateAbout(any(), any()) }
        coVerify(exactly = 0) { users.updatePhoto(any(), any()) }
    }

    @Test
    fun `an edit that cannot be published is reported and not shown`() = runTest {
        coEvery { users.updateDisplayName(any(), any()) } coAnswers { awaitCancellation() }
        val repository = repository(isDecoy = false)
        val failure = runCatching { repository.updateName("Offline") }.exceptionOrNull()
        assertTrue(failure is DomainError.Network)
        assertEquals("rina", repository.observe().first()?.displayName)
    }
}
