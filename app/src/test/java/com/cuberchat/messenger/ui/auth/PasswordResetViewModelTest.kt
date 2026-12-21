package com.cuberchat.messenger.ui.auth

import com.cuberchat.messenger.R
import com.cuberchat.messenger.domain.model.DomainError
import com.cuberchat.messenger.domain.repository.PasswordResetRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PasswordResetViewModelTest {

    private class FakeRepository : PasswordResetRepository {
        val requested = mutableListOf<String>()
        val confirmed = mutableListOf<Triple<String, String, String>>()
        var failure: Exception? = null

        override suspend fun requestCode(email: String) {
            failure?.let { throw it }
            requested += email
        }

        override suspend fun confirm(email: String, code: String, newPassword: String) {
            failure?.let { throw it }
            confirmed += Triple(email, code, newPassword)
        }
    }

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeRepository()
    private val viewModel by lazy { PasswordResetViewModel(repository) }
    private val state get() = viewModel.state.value

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `full flow resets the password and wipes the secrets`() = runTest(dispatcher) {
        viewModel.open("alice@example.com")
        viewModel.sendCode()
        runCurrent()
        assertEquals(ResetStep.EnterCode, state.step)

        viewModel.onCodeChange("12 34-567")
        assertEquals("123456", state.code)
        viewModel.onPasswordChange("new-password")
        viewModel.confirm()
        advanceUntilIdle()

        assertEquals(listOf(Triple("alice@example.com", "123456", "new-password")), repository.confirmed)
        assertEquals(PasswordResetUiState(step = ResetStep.Done, email = "alice@example.com"), state)
    }

    @Test
    fun `invalid input never reaches the server`() = runTest(dispatcher) {
        viewModel.open("nope")
        viewModel.sendCode()
        advanceUntilIdle()
        assertEquals(R.string.error_email_invalid, state.emailError)

        viewModel.onEmailChange("alice@example.com")
        viewModel.sendCode()
        runCurrent()
        viewModel.onCodeChange("123")
        viewModel.onPasswordChange("short")
        viewModel.confirm()
        assertEquals(R.string.error_code_incomplete, state.codeError)
        assertEquals(R.string.error_password_short, state.passwordError)
        assertEquals(1, repository.requested.size)
        assertEquals(0, repository.confirmed.size)
    }

    @Test
    fun `another code can be requested only after the cooldown`() = runTest(dispatcher) {
        viewModel.open("alice@example.com")
        viewModel.sendCode()
        runCurrent()
        viewModel.sendCode()
        runCurrent()
        assertEquals(1, repository.requested.size)

        advanceTimeBy(PasswordResetViewModel.RESEND_SECONDS * 1_000L + 1)
        assertEquals(0, state.resendInSeconds)
        viewModel.sendCode()
        runCurrent()
        assertEquals(2, repository.requested.size)
    }

    @Test
    fun `a wrong code shows an error and allows another try`() = runTest(dispatcher) {
        viewModel.open("alice@example.com")
        viewModel.sendCode()
        runCurrent()
        repository.failure = DomainError.InvalidResetCode()
        viewModel.onCodeChange("123456")
        viewModel.onPasswordChange("new-password")
        viewModel.confirm()
        runCurrent()
        assertEquals(R.string.error_reset_code_invalid, state.formError)
        assertEquals(ResetStep.EnterCode, state.step)

        viewModel.onCodeChange("654321")
        assertNull(state.formError)
        repository.failure = null
        viewModel.confirm()
        advanceUntilIdle()
        assertEquals(ResetStep.Done, state.step)
    }

    @Test
    fun `closing discards everything typed`() = runTest(dispatcher) {
        viewModel.open("alice@example.com")
        viewModel.sendCode()
        runCurrent()
        viewModel.onPasswordChange("new-password")
        viewModel.close()
        advanceUntilIdle()
        assertEquals(PasswordResetUiState(), state)
    }
}
