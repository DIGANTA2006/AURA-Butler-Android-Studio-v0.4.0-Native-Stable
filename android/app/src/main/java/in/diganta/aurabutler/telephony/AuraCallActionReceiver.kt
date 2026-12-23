package `in`.diganta.aurabutler.telephony

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import `in`.diganta.aurabutler.callassistant.CallAssistantServiceOps

/** Handles only explicit user actions attached to AURA's call notification. */
class AuraCallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val callAssistantAction = intent.action
        if (callAssistantAction != null && callAssistantAction.startsWith(CA_PREFIX)) {
            handleCallAssistantAction(context, callAssistantAction)
            return
        }
        val id = intent.getStringExtra(EXTRA_CALL_ID) ?: return
        when (intent.action) {
            ACTION_ANSWER -> AuraCallRegistry.answer(id)
            ACTION_REJECT -> AuraCallRegistry.reject(id)
            ACTION_DISCONNECT -> AuraCallRegistry.disconnect(id)
        }
    }

    private fun handleCallAssistantAction(context: Context, action: String) {
        when (action) {
            ACTION_CA_ANSWER_NOW -> CallAssistantServiceOps.answerNow(context)
            ACTION_CA_DECLINE, ACTION_CA_END_CALL -> CallAssistantServiceOps.endCall(context)
            ACTION_CA_TAKE_OVER -> CallAssistantServiceOps.takeOver(context)
            ACTION_CA_START_SPEAKING -> Unit // outbound booking flow is not wired yet
        }
    }

    companion object {
        const val EXTRA_CALL_ID = "aura_call_id"
        const val ACTION_ANSWER = "in.diganta.aurabutler.telephony.ANSWER"
        const val ACTION_REJECT = "in.diganta.aurabutler.telephony.REJECT"
        const val ACTION_DISCONNECT = "in.diganta.aurabutler.telephony.DISCONNECT"
        const val CA_PREFIX = "in.diganta.aurabutler.telephony.CA_"
        const val ACTION_CA_ANSWER_NOW = CA_PREFIX + "ANSWER_NOW"
        const val ACTION_CA_DECLINE = CA_PREFIX + "DECLINE"
        const val ACTION_CA_END_CALL = CA_PREFIX + "END_CALL"
        const val ACTION_CA_TAKE_OVER = CA_PREFIX + "TAKE_OVER"
        const val ACTION_CA_START_SPEAKING = CA_PREFIX + "START_SPEAKING"
    }
}
