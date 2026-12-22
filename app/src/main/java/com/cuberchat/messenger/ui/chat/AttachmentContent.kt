package com.cuberchat.messenger.ui.chat

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.cuberchat.messenger.R
import com.cuberchat.messenger.data.media.VoicePlayback
import com.cuberchat.messenger.domain.model.ChatMessage
import com.cuberchat.messenger.domain.model.GeoPoint
import com.cuberchat.messenger.domain.model.MessageKind
import com.cuberchat.messenger.ui.common.decodeChatPhoto
import com.cuberchat.messenger.ui.common.formatCallDuration
import com.cuberchat.messenger.ui.theme.CipherColors
import com.cuberchat.messenger.ui.theme.MonoType
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** What message bubbles need to show and play attachments. */
class AttachmentAccess(
    val load: suspend (messageId: String) -> ByteArray?,
    val playback: VoicePlayback?,
    val positionMs: () -> Long,
    val toggleVoice: (messageId: String) -> Unit,
)

@Composable
fun MessageBody(message: ChatMessage, attachments: AttachmentAccess) {
    when (message.kind) {
        MessageKind.PHOTO -> PhotoContent(message.id, attachments)
        MessageKind.VOICE -> VoiceContent(message.id, message.text.toLongOrNull() ?: 0, attachments)
        MessageKind.LOCATION -> LocationContent(message.text)
        else -> Text(message.text, style = MaterialTheme.typography.bodyLarge, color = CipherColors.TextPrimary)
    }
}

private sealed interface PhotoState {
    data object Loading : PhotoState
    data object Unreadable : PhotoState
    data class Ready(val image: ImageBitmap) : PhotoState
}

@Composable
private fun PhotoContent(messageId: String, attachments: AttachmentAccess) {
    val photo by produceState<PhotoState>(PhotoState.Loading, messageId) {
        val jpeg = attachments.load(messageId)
        val image = withContext(Dispatchers.Default) { jpeg?.let(::decodeChatPhoto) }
        value = image?.let(PhotoState::Ready) ?: PhotoState.Unreadable
    }
    var fullScreen by remember { mutableStateOf(false) }
    Box(
        Modifier.size(240.dp).clip(RoundedCornerShape(10.dp)).background(CipherColors.ContainerLowest),
        contentAlignment = Alignment.Center,
    ) {
        when (val state = photo) {
            PhotoState.Loading -> CircularProgressIndicator(color = CipherColors.EmeraldBright)
            PhotoState.Unreadable -> Text(stringResource(R.string.chat_photo_unreadable), color = CipherColors.TextMuted)
            is PhotoState.Ready -> {
                Image(
                    state.image,
                    contentDescription = stringResource(R.string.chat_photo),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clickable { fullScreen = true },
                )
                if (fullScreen) FullScreenPhoto(state.image, onClose = { fullScreen = false })
            }
        }
    }
}

/** The dialog inherits FLAG_SECURE from the activity (the default secure policy). */
@Composable
private fun FullScreenPhoto(image: ImageBitmap, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        val transform = rememberTransformableState { zoom, pan, _ ->
            scale = (scale * zoom).coerceIn(1f, MAX_ZOOM)
            offset = if (scale == 1f) Offset.Zero else offset + pan
        }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            Image(
                image,
                contentDescription = stringResource(R.string.chat_photo),
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().transformable(transform).graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
            )
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(8.dp)) {
                Icon(painterResource(R.drawable.ic_close), stringResource(R.string.back), tint = Color.White)
            }
        }
    }
}

@Composable
private fun VoiceContent(messageId: String, durationMs: Long, attachments: AttachmentAccess) {
    val current = attachments.playback?.takeIf { it.messageId == messageId }
    val position by produceState(0L, current) {
        value = if (current == null) 0 else attachments.positionMs()
        while (current?.playing == true) {
            delay(POSITION_POLL_MS)
            value = attachments.positionMs()
        }
    }
    val playing = current?.playing == true
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(onClick = { attachments.toggleVoice(messageId) }, shape = CircleShape, color = CipherColors.Emerald, modifier = Modifier.size(44.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play),
                    stringResource(if (playing) R.string.chat_voice_pause else R.string.chat_voice_play),
                    tint = CipherColors.Canvas,
                )
            }
        }
        LinearProgressIndicator(
            progress = { if (durationMs > 0) (position.toFloat() / durationMs).coerceIn(0f, 1f) else 0f },
            color = CipherColors.EmeraldBright,
            trackColor = CipherColors.ContainerHighest,
            modifier = Modifier.width(130.dp),
        )
        Text(formatCallDuration((if (current != null) position else durationMs) / 1000), style = MonoType.medium, color = CipherColors.TextMuted)
    }
}

/** No map preview: loading one would tell a map server where the contact is. */
@Composable
private fun LocationContent(encoded: String) {
    val point = remember(encoded) { GeoPoint.parse(encoded) } ?: return
    val context = LocalContext.current
    Row(
        Modifier.clip(RoundedCornerShape(10.dp)).clickable { openInMaps(context, point) }.padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(painterResource(R.drawable.ic_location), null, tint = CipherColors.EmeraldBright, modifier = Modifier.size(32.dp))
        Column {
            Text(stringResource(R.string.chat_location), style = MaterialTheme.typography.titleMedium, color = CipherColors.TextPrimary)
            Text(
                String.format(Locale.ROOT, "%.5f, %.5f", point.latitude, point.longitude),
                style = MonoType.medium,
                color = CipherColors.TextMuted,
            )
            Text(stringResource(R.string.chat_location_open), style = MonoType.medium, color = CipherColors.EmeraldBright)
        }
    }
}

private fun openInMaps(context: Context, point: GeoPoint) {
    val place = point.encode()
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$place?q=$place")))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.chat_location_no_maps, Toast.LENGTH_LONG).show()
    }
}

private const val MAX_ZOOM = 5f
private const val POSITION_POLL_MS = 200L
