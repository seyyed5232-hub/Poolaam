package app.pool.money

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import android.provider.Telephony

internal fun smsMultipartSender(senders: List<String?>): String? {
    val first = senders.firstOrNull()?.takeIf { it.isNotBlank() } ?: return null
    if (senders.any { it != first }) return null
    return first
}

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val msgs = Telephony.Sms.Intents.getMessagesFromIntent(i) ?: return
        if (msgs.isEmpty()) return
        val sender = smsMultipartSender(msgs.map { it.originatingAddress }) ?: return
        val body = msgs.joinToString("") { it.messageBody ?: "" }
        val receivedAt = msgs.minOfOrNull { it.timestampMillis } ?: System.currentTimeMillis()

        // Database access and notification work must not block the receiver's main thread.
        // goAsync keeps the broadcast active while this short task runs off-thread.
        val pendingResult = goAsync()
        try {
            Thread({
                try {
                    Ingest.handle(c.applicationContext, sender, body, receivedAt)
                } catch (e: Exception) {
                    // Do not log exception messages or SMS contents; bank messages contain sensitive data.
                    Log.e("PoolaamSms", "Failed to process incoming bank SMS (${e.javaClass.simpleName})")
                } finally {
                    pendingResult.finish()
                }
            }, "PoolaamSmsReceiver").start()
        } catch (e: Exception) {
            pendingResult.finish()
            Log.e("PoolaamSms", "Failed to start SMS processing (${e.javaClass.simpleName})")
        }
    }
}

class ConfirmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val id = i.getLongExtra("id", -1L)
        if (id < 0) return
        val saved = Repo.setSaved(c, id)
        Notifier.cancel(c, id)
        if (saved) {
            Repo.transferPeerForTransaction(c, id)?.let { Notifier.cancel(c, it.id) }
            Notifier.showSaved(c, id)
        }
    }
}
