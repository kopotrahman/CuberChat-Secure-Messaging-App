package com.cuberchat.messenger.ui.safety

import android.content.ClipData
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cuberchat.messenger.R
import com.cuberchat.messenger.ui.common.Avatar
import com.cuberchat.messenger.ui.common.CipherCard
import com.cuberchat.messenger.ui.common.EmptyState
import com.cuberchat.messenger.ui.common.StatusPill
import com.cuberchat.messenger.ui.theme.CipherColors
import com.cuberchat.messenger.ui.theme.MonoType
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SafetyNumberScreen(onBack: () -> Unit, viewModel: SafetyNumberViewModel = hiltViewModel()) {
    val contact by viewModel.contact.collectAsStateWithLifecycle()
    val blocks by viewModel.safetyNumber.collectAsStateWithLifecycle()
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val name = contact?.displayName.orEmpty()

    Scaffold(
        containerColor = CipherColors.Canvas,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CipherColors.Canvas),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back), tint = CipherColors.TextPrimary)
                    }
                },
                title = { Text(stringResource(R.string.safety_title), color = CipherColors.TextPrimary) },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            CipherCard(Modifier.fillMaxWidth(), highlighted = contact?.verified == true) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Avatar(name, contact?.verified == true, photo = contact?.photo)
                    Column(Modifier.weight(1f)) {
                        Text(name, style = MaterialTheme.typography.titleMedium, color = CipherColors.TextPrimary)
                        Text(contact?.email.orEmpty(), style = MonoType.medium, color = CipherColors.TextMuted)
                    }
                    if (contact?.verified == true) StatusPill(stringResource(R.string.contact_verified), R.drawable.ic_verified)
                }
                Text(
                    stringResource(R.string.safety_explainer, name),
                    style = MaterialTheme.typography.bodyMedium,
                    color = CipherColors.TextMuted,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }

            val number = blocks
            if (number == null) {
                EmptyState(stringResource(R.string.safety_no_key, name))
                return@Column
            }

            Surface(shape = RoundedCornerShape(16.dp), color = CipherColors.Container, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                QrCode(content = "cuberchat-safety:v1:" + number.joinToString(""), size = 200.dp, modifier = Modifier.padding(16.dp))
            }

            CipherCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.safety_blocks), style = MaterialTheme.typography.titleMedium, color = CipherColors.TextPrimary, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        scope.launch {
                            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("safety number", number.joinToString(" "))))
                        }
                    }) {
                        Icon(painterResource(R.drawable.ic_copy), null, modifier = Modifier.size(16.dp))
                        Text(" " + stringResource(R.string.copy), style = MonoType.medium)
                    }
                }
                number.chunked(4).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { block ->
                            Surface(shape = RoundedCornerShape(8.dp), color = CipherColors.ContainerLow, modifier = Modifier.weight(1f)) {
                                Text(block, style = MonoType.large, color = CipherColors.TextPrimary, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 10.dp))
                            }
                        }
                    }
                }
            }

            if (contact?.verified == true) {
                OutlinedButton(onClick = { viewModel.setVerified(false) }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = CircleShape) {
                    Text(stringResource(R.string.safety_clear_verified))
                }
            } else {
                Button(
                    onClick = { viewModel.setVerified(true) },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = CipherColors.EmeraldBright, contentColor = CipherColors.Canvas),
                ) {
                    Icon(painterResource(R.drawable.ic_verified), null)
                    Text("  " + stringResource(R.string.safety_mark_verified))
                }
            }
        }
    }
}
