package `in`.diganta.aurabutler.callassistant

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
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
import `in`.diganta.aurabutler.telephony.AuraPhoneActivity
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
                    "AI conversations use AURA VoIP",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Android does not provide ordinary apps with the two-way audio stream of a cellular SIM call. AURA therefore cannot reliably listen to, speak into, or record a SIM call. Automatic SIM answering and the old simulated AI call loop are disabled.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "For an AI voice conversation, configure the owner-hosted AURA VoIP endpoint below. It uses your own server and does not dial normal telephone numbers.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        AuraVoipCard(context)

        OutlinedButton(
            onClick = {
                runCatching {
                    context.startActivity(Intent(context, AuraPhoneActivity::class.java))
                }.onFailure {
                    android.widget.Toast.makeText(
                        context,
                        "Could not open AURA Native Phone: ${it.message ?: "unknown error"}",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Open SIM calls and call history")
        }

        Spacer(Modifier.height(12.dp))
    }
}
