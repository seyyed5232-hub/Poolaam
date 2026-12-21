package app.pool.money

import android.content.Context
import java.security.MessageDigest

object Ingest {
    fun handle(
        c: Context,
        sender: String,
        body: String,
        receivedAt: Long = System.currentTimeMillis()
    ) {
        val parsed = SmsParser.parse(body) ?: return
        if (SmsParser.isPromo(body)) return

        val account = Repo.accountFor(c, sender, parsed.hint)
        if (account == null) {
            if (parsed.balance != null) Notifier.unknown(c, sender, parsed)
            return
        }

        // Android's SMS timestamp is stable when the same broadcast is delivered again.
        val keySource = sender.trim() + "\u0000" + receivedAt + "\u0000" + body.trim()
        val smsKey = MessageDigest.getInstance("SHA-256")
            .digest(keySource.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

        val pending = Tx(
            id = 0L,
            accountId = account.id,
            ts = receivedAt,
            type = parsed.type,
            amount = parsed.amount,
            balance = parsed.balance,
            fee = 0L,
            groupId = null,
            status = "pending",
            raw = body,
            note = "",
            smsKey = smsKey
        )

        val result = Repo.insertSmsAndMatch(c, pending) ?: return
        val current = result.tx
        val peer = result.peer
        if (peer == null) {
            Notifier.show(c, current, account.name)
            return
        }

        val outgoing = if (current.type == "out") current else peer
        val incoming = if (current.type == "in") current else peer
        val names = Repo.accounts(c).associateBy { it.id }
        Notifier.cancel(c, peer.id)
        Notifier.showTransfer(
            c,
            outgoing,
            names[outgoing.accountId]?.name ?: "?",
            names[incoming.accountId]?.name ?: "?"
        )
    }
}
