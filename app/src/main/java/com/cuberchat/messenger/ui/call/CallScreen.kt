package com.cuberchat.messenger.ui.call

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cuberchat.messenger.R
import com.cuberchat.messenger.domain.call.CallDirection
import com.cuberchat.messenger.domain.call.CallEndReason
import com.cuberchat.messenger.domain.call.CallPhase
import com.cuberchat.messenger.domain.call.CallState
import com.cuberchat.messenger.ui.common.formatCallDuration
import com.cuberchat.messenger.ui.theme.CipherColors
import com.cuberchat.messenger.ui.theme.MonoType
import kotlinx.coroutines.delay

/**
 * Drawn above the unlocked app while a call exists. Takes the whole screen
 * and consumes Back, so the call is never hidden behind a chat by accident;
 * the ongoing notification brings the user back after leaving the app.
 */
@Composable
fun CallOverlay(viewModel: CallViewModel = hiltViewModel()) {
    val call by viewModel.call.collectAsStateWithLifecycle()
    val current = call ?: return
    val localVideo by viewModel.localVideo.collectAsStateWithLifecycle()
    val remoteVideo by viewModel.remoteVideo.collectAsStateWithLifecycle()
    val requestPermissions = rememberCallPermissionRequest()
    val requestCamera = rememberCallPermissionRequest(cameraRequired = true)

    BackHandler { }

    Box(
        Modifier
            .fillMaxSize()
            .background(CipherColors.ContainerLowest),
    ) {
        val remote = remoteVideo
        if (current.remoteVideoOn && remote != null && current.phase == CallPhase.CONNECTED) {
            VideoRenderer(remote, viewModel.eglContext, Modifier.fillMaxSize())
        } else {
            PeerBackdrop(current)
        }

        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            CallHeader(current)
            Spacer(Modifier.weight(1f))
            CallControls(
                call = current,
                onAccept = { requestPermissions(current.isVideo, viewModel::accept) },
                onDecline = viewModel::decline,
                onHangUp = viewModel::hangUp,
                onToggleMute = viewModel::toggleMute,
                onToggleSpeaker = viewModel::toggleSpeaker,
                onToggleCamera = { if (current.cameraOn) viewModel.toggleCamera() else requestCamera(true, viewModel::turnOnCamera) },
                onSwitchCamera = viewModel::switchCamera,
            )
        }

        val local = localVideo
        if (current.isVideo && current.cameraOn && local != null && current.phase != CallPhase.ENDED) {
            VideoRenderer(
                track = local,
                eglContext = viewModel.eglContext,
                mirror = current.frontCamera,
                overlay = true,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 96.dp, end = 16.dp)
                    .size(width = 108.dp, height = 160.dp)
                    .clip(RoundedCornerShape(16.dp)),
            )
        }
    }
}

/** Avatar initial on a soft gradient: voice calls, and video while the other camera is off. */
@Composable
private fun PeerBackdrop(call: CallState) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(CipherColors.ContainerHigh, CipherColors.ContainerLowest))),
        contentAlignment = Alignment.Center,
    ) {
        Surface(shape = CircleShape, color = CipherColors.Emerald.copy(alpha = 0.18f), modifier = Modifier.size(120.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    call.peerName.trim().take(1).uppercase().ifEmpty { "?" },
                    style = MaterialTheme.typography.displayMedium,
                    color = CipherColors.EmeraldBright,
                )
            }
        }
    }
}

@Composable
private fun CallHeader(call: CallState) {
    Column(
        Modifier.fillMaxWidth().padding(top = 32.dp, start = 24.dp, end = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(painterResource(R.drawable.ic_lock), null, tint = CipherColors.EmeraldBright, modifier = Modifier.size(11.dp))
            Text(stringResource(R.string.call_e2ee), style = MonoType.small, color = CipherColors.EmeraldBright)
        }
        Spacer(Modifier.height(12.dp))
        Text(call.peerName, style = MaterialTheme.typography.headlineMedium, color = CipherColors.TextPrimary)
        Spacer(Modifier.height(6.dp))
        Text(statusText(call), style = MonoType.large, color = CipherColors.TextMuted)
    }
}

@Composable
private fun statusText(call: CallState): String = when (call.phase) {
    CallPhase.RINGING -> when {
        call.direction == CallDirection.OUTGOING -> stringResource(R.string.call_status_calling)
        call.isVideo -> stringResource(R.string.call_status_incoming_video)
        else -> stringResource(R.string.call_status_incoming_audio)
    }
    CallPhase.CONNECTING -> stringResource(R.string.call_status_connecting)
    CallPhase.CONNECTED -> callTimer(call.connectedAtElapsed)
    CallPhase.ENDED -> stringResource(endReasonText(call.endReason))
}

@StringRes
private fun endReasonText(reason: CallEndReason?): Int = when (reason) {
    CallEndReason.DECLINED -> R.string.call_end_declined
    CallEndReason.REJECTED -> R.string.call_end_rejected
    CallEndReason.BUSY -> R.string.call_end_busy
    CallEndReason.NO_ANSWER -> R.string.call_end_no_answer
    CallEndReason.MISSED -> R.string.call_end_missed
    CallEndReason.FAILED -> R.string.call_end_failed
    CallEndReason.HUNG_UP, CallEndReason.REMOTE_HUNG_UP, null -> R.string.call_status_ended
}

/** "0:42", ticking once a second. */
@Composable
private fun callTimer(connectedAtElapsed: Long?): String {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(connectedAtElapsed) {
        while (true) {
            now = SystemClock.elapsedRealtime()
            delay(1_000)
        }
    }
    val start = connectedAtElapsed ?: now
    return formatCallDuration((now - start) / 1000)
}

@Composable
private fun CallControls(
    call: CallState,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onHangUp: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleCamera: () -> Unit,
    onSwitchCamera: () -> Unit,
) {
    val modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp)
    when {
        call.phase == CallPhase.ENDED -> Spacer(Modifier.height(96.dp))
        call.direction == CallDirection.INCOMING && call.phase == CallPhase.RINGING ->
            Row(modifier, horizontalArrangement = Arrangement.SpaceEvenly) {
                RoundAction(R.drawable.ic_call_end, R.string.call_decline, CipherColors.CallEnd, onDecline, large = true)
                RoundAction(
                    if (call.isVideo) R.drawable.ic_videocam else R.drawable.ic_call,
                    R.string.call_accept,
                    CipherColors.Emerald,
                    onAccept,
                    large = true,
                )
            }
        else -> Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                ToggleAction(
                    if (call.micMuted) R.drawable.ic_mic_off else R.drawable.ic_mic,
                    if (call.micMuted) R.string.call_unmute else R.string.call_mute,
                    active = call.micMuted,
                    onClick = onToggleMute,
                )
                ToggleAction(R.drawable.ic_volume_up, R.string.call_speaker, active = call.speakerOn, onClick = onToggleSpeaker)
                if (call.isVideo) {
                    ToggleAction(
                        if (call.cameraOn) R.drawable.ic_videocam else R.drawable.ic_videocam_off,
                        R.string.call_camera,
                        active = !call.cameraOn,
                        onClick = onToggleCamera,
                    )
                    ToggleAction(R.drawable.ic_flip_camera, R.string.call_flip_camera, active = false, onClick = onSwitchCamera)
                } else {
                    ToggleAction(
                        R.drawable.ic_videocam,
                        R.string.call_add_video,
                        active = false,
                        enabled = call.phase == CallPhase.CONNECTED,
                        onClick = onToggleCamera,
                    )
                }
            }
            Spacer(Modifier.height(28.dp))
            RoundAction(R.drawable.ic_call_end, R.string.call_hang_up, CipherColors.CallEnd, onHangUp, large = true)
        }
    }
}

@Composable
private fun RoundAction(@DrawableRes icon: Int, @StringRes label: Int, color: Color, onClick: () -> Unit, large: Boolean = false) {
    val size = if (large) 72.dp else 56.dp
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FilledIconButton(
            onClick = onClick,
            modifier = Modifier.size(size),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = color, contentColor = Color.White),
        ) {
            Icon(painterResource(icon), contentDescription = stringResource(label), modifier = Modifier.size(if (large) 32.dp else 24.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(stringResource(label), style = MonoType.medium, color = CipherColors.TextPrimary)
    }
}

/** A switch-like control: highlighted while [active] (muted, speaker on, camera off). */
@Composable
private fun ToggleAction(
    @DrawableRes icon: Int,
    @StringRes label: Int,
    active: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(72.dp)) {
        FilledIconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.size(56.dp),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = if (active) CipherColors.TextPrimary else CipherColors.ContainerHighest.copy(alpha = 0.85f),
                contentColor = if (active) CipherColors.Canvas else CipherColors.TextPrimary,
            ),
        ) {
            Icon(painterResource(icon), contentDescription = stringResource(label))
        }
        Spacer(Modifier.height(8.dp))
        Text(stringResource(label), style = MonoType.small, color = CipherColors.TextMuted)
    }
}
