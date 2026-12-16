package app.pool.money

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val msgs = Telephony.Sms.Intents.getMessagesFromIntent(i) ?: return
        if (msgs.isEmpty()) return
        val body = msgs.joinToString("") { it.messageBody ?: "" }
        val sender = msgs[0].originatingAddress ?: ""
        try {
            Ingest.handle(c, sender, body)
        } catch (e: Exception) {
        }
    }
}

class ConfirmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val id = i.getLongExtra("id", -1L)
        if (id < 0) return
        Repo.setSaved(c, id)
        Notifier.cancel(c, id)
        Notifier.showSaved(c, id)
    }
}
