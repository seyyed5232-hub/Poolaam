package app.pool.money

import android.content.Context

object Ingest {
    fun handle(c: Context, sender: String, body: String) {
        val r = SmsParser.parse(body) ?: return
        if (SmsParser.isPromo(body)) return
        val acc = Repo.accountFor(c, sender, r.hint)
        if (acc == null) {
            if (r.balance == null) return
            Notifier.unknown(c, sender, r)
            return
        }
        val t0 = Tx(0L, acc.id, System.currentTimeMillis(), r.type, r.amount, r.balance, 0L, null, "pending", body, "")
        val id = Repo.insertTx(c, t0)
        val t = t0.copy(id = id)

        val peer = Repo.matchTransfer(c, t)
        if (peer == null) {
            Notifier.show(c, t, acc.name)
            return
        }
        val o = if (t.type == "out") t else peer
        val i = if (t.type == "out") peer else t
        Repo.link(c, o, i)
        val names = Repo.accounts(c).associateBy { it.id }
        Notifier.cancel(c, peer.id)
        Notifier.showTransfer(
            c,
            o.copy(fee = o.amount - i.amount, groupId = o.id),
            names[o.accountId]?.name ?: "?",
            names[i.accountId]?.name ?: "?"
        )
    }
}
