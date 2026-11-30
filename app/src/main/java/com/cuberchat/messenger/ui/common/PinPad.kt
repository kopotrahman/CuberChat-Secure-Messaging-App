package com.cuberchat.messenger.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.cuberchat.messenger.R
import com.cuberchat.messenger.ui.theme.CipherColors

const val PIN_LENGTH = 6

/** Filled/empty dots for the entered PIN. Never renders the digits themselves. */
@Composable
fun PinDots(filled: Int, isError: Boolean = false) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.semantics { contentDescription = "$filled of $PIN_LENGTH digits entered" },
    ) {
        repeat(PIN_LENGTH) { index ->
            val color = when {
                isError -> CipherColors.Danger
                index < filled -> CipherColors.EmeraldBright
                else -> CipherColors.ContainerHighest
            }
            Box(Modifier.size(14.dp).background(color, CircleShape))
        }
    }
}

/**
 * Numeric keypad. Digits are laid out in a fixed order. [onBiometric] adds a
 * fingerprint key in the bottom-left slot when biometric unlock is available.
 */
@Composable
fun PinPad(
    enabled: Boolean,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onBiometric: (() -> Unit)? = null,
) {
    val rows = listOf("123", "456", "789")
    Column(verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                row.forEach { digit -> PadKey(enabled, onClick = { onDigit(digit) }) { DigitLabel(digit) } }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            if (onBiometric != null) {
                PadKey(enabled, onClick = onBiometric) {
                    Icon(
                        painterResource(R.drawable.ic_fingerprint),
                        contentDescription = stringResource(R.string.lock_use_biometric),
                        tint = CipherColors.EmeraldBright,
                        modifier = Modifier.size(30.dp),
                    )
                }
            } else {
                Box(Modifier.size(KEY_SIZE))
            }
            PadKey(enabled, onClick = { onDigit('0') }) { DigitLabel('0') }
            PadKey(enabled, onClick = onBackspace) {
                Icon(
                    painterResource(R.drawable.ic_backspace),
                    contentDescription = stringResource(R.string.pin_delete),
                    tint = CipherColors.TextMuted,
                )
            }
        }
    }
}

@Composable
private fun DigitLabel(digit: Char) {
    Text(text = digit.toString(), style = MaterialTheme.typography.headlineMedium, color = CipherColors.TextPrimary)
}

@Composable
private fun PadKey(enabled: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = CipherColors.Container,
        border = BorderStroke(1.dp, CipherColors.GhostStroke),
        modifier = Modifier.size(KEY_SIZE),
    ) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}

private val KEY_SIZE = 72.dp
