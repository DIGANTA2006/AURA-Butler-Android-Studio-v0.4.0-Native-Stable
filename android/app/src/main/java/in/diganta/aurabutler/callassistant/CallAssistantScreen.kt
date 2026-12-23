package `in`.diganta.aurabutler.callassistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import `in`.diganta.aurabutler.model.ButlerSettings
import `in`.diganta.aurabutler.telephony.AuraVoipCard

/**
 * Call assistance entry point.
 *
 * Ordinary Android apps cannot receive or inject two-way SIM-call audio. The
 * supported AI conversation route is the separately initiated, owner-hosted
 * AURA VoIP session. SIM call controls remain in AURA Native Phone.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallAssistantScreen(
    settings: ButlerSettings,
    onSave: (ButlerSettings) -> Unit,
    onStopLegacyAssistant: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current

    // Retire the old SIM auto-answer service: its microphone foreground service
    // competes with the real wake-word listener and its carrier-audio path is unsupported.
    LaunchedEffect(Unit) {
        onStopLegacyAssistant()
        if (settings.callAssistant.enabled) {
            onSave(
                settings.copy(
                    callAssistant = settings.callAssistant.copy(enabled = false)
                )
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TopAppBar(
            title = { Text("Call Assistant") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                }
            }
        )

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "AURA works alongside your existing Phone app",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "AURA will not request Android's default-phone role and will not replace your current Phone app. Your existing Phone app remains responsible for the normal incoming-call screen, call audio and SIM call controls.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "Important limitation: Android does not give ordinary third-party apps the two-way audio stream of a cellular call. AURA can monitor call state and, where Android permits, request call actions, but it cannot reliably listen to the caller or speak into a SIM call as an AI assistant. The old simulated SIM-call conversation has therefore been disabled rather than presented as working.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "AURA VoIP below is a separate AI conversation with your own server. It does not dial a normal SIM/landline number.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        AuraVoipCard(context)

        Spacer(Modifier.height(12.dp))
    }
}
