package app.pool.money

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import android.provider.Telephony

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val msgs = Telephony.Sms.Intents.getMessagesFromIntent(i) ?: return
        if (msgs.isEmpty()) return
        val body = msgs.joinToString("") { it.messageBody ?: "" }
        val sender = msgs[0].originatingAddress ?: ""
        val receivedAt = msgs.minOfOrNull { it.timestampMillis } ?: System.currentTimeMillis()
        try {
            Ingest.handle(c, sender, body, receivedAt)
        } catch (e: Exception) {
            // Do not log exception messages or SMS contents; bank messages contain sensitive data.
            Log.e("PoolaamSms", "Failed to process incoming bank SMS (${e.javaClass.simpleName})")
        }
    }
}

class ConfirmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val id = i.getLongExtra("id", -1L)
        if (id < 0) return
        val transferPeer = Repo.transferPeerForTransaction(c, id)
        val saved = Repo.setSaved(c, id)
        Notifier.cancel(c, id)
        if (saved) {
            transferPeer?.let { Notifier.cancel(c, it.id) }
            Notifier.showSaved(c, id)
        }
    }
}
