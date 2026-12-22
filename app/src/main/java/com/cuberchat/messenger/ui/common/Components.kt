package com.cuberchat.messenger.ui.common

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cuberchat.messenger.ui.theme.CipherColors
import com.cuberchat.messenger.ui.theme.MonoType

/** Tonal card with a 1dp ghost stroke: the design system's elevation, no shadows. */
@Composable
fun CipherCard(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = CipherColors.Container,
        border = BorderStroke(1.dp, if (highlighted) CipherColors.Emerald.copy(alpha = 0.35f) else CipherColors.GhostStroke),
    ) {
        Column(modifier = Modifier.padding(16.dp), content = content)
    }
}

/** Pill with an icon and a monospaced label, e.g. "END-TO-END ENCRYPTED". */
@Composable
fun StatusPill(
    text: String,
    @DrawableRes icon: Int? = null,
    color: Color = CipherColors.EmeraldBright,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = color.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.4f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            icon?.let { Icon(painterResource(it), contentDescription = null, tint = color, modifier = Modifier.size(12.dp)) }
            Text(text = text, style = MonoType.medium, color = color)
        }
    }
}

/** Monospaced section header in emerald, as in the settings design. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = MonoType.medium,
        color = CipherColors.EmeraldBright,
        modifier = modifier.padding(horizontal = 4.dp, vertical = 8.dp),
    )
}

/** Photo, or initials without one, with an emerald ring when the contact's key is verified. */
@Composable
fun Avatar(name: String, verified: Boolean, size: Dp = 48.dp, photo: String? = null) {
    val image = rememberProfilePhoto(photo)
    Surface(
        shape = CircleShape,
        color = if (verified) CipherColors.Emerald else CipherColors.ContainerHighest,
        border = BorderStroke(2.dp, if (verified) CipherColors.Signal else CipherColors.GhostStroke),
        modifier = Modifier.size(size),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (image != null) {
                Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                return@Box
            }
            Text(
                text = initials(name),
                style = if (size > 80.dp) MaterialTheme.typography.displaySmall else MaterialTheme.typography.titleMedium,
                color = if (verified) CipherColors.Canvas else CipherColors.TextPrimary,
            )
        }
    }
}

/** Centered muted text for empty and error states. */
@Composable
fun EmptyState(text: String, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text = text, style = MaterialTheme.typography.bodyMedium, color = CipherColors.TextMuted)
    }
}

private fun initials(name: String): String =
    name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }.ifEmpty { "?" }
