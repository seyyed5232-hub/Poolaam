package app.pool.money

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

object Notifier {
    private const val CH = "tx"

    private fun code(id: Long): Int = (id % Int.MAX_VALUE).toInt()

    fun ensureChannel(c: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = c.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CH, "Transactions", NotificationManager.IMPORTANCE_HIGH)
            )
        }
    }

    fun cancel(c: Context, id: Long) {
        c.getSystemService(NotificationManager::class.java).cancel(code(id))
    }

    private fun openIntent(c: Context, id: Long): Intent =
        Intent(c, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra("open_tx_id", id)
        }

    private fun post(c: Context, id: Long, title: String, body: String, withConfirm: Boolean) {
        ensureChannel(c)
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val k = code(id)
        val open = PendingIntent.getActivity(c, k, openIntent(c, id), flags)
        val b = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(c, CH)
        } else {
            Notification.Builder(c).setPriority(Notification.PRIORITY_HIGH)
        }
            .setSmallIcon(android.R.drawable.stat_notify_more)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(open)
            .setAutoCancel(true)
        if (withConfirm) {
            val confirm = PendingIntent.getBroadcast(
                c, k,
                Intent(c, ConfirmReceiver::class.java).putExtra("id", id),
                flags
            )
            b.addAction(Notification.Action.Builder(null, "ثبت", confirm).build())
        }
        c.getSystemService(NotificationManager::class.java).notify(k, b.build())
    }

    fun show(c: Context, tx: Tx, accName: String) {
        val sign = if (tx.type == "in") "+" else "-"
        val title = sign + Money.fmt(tx.amount) + " تومان"
        val body = if (tx.balance != null) {
            accName + " · مانده: " + Money.fmt(tx.balance) + " تومان"
        } else {
            accName + " · مانده در پیامک پیدا نشد"
        }
        post(c, tx.id, title, body, true)
    }

    fun showTransfer(c: Context, out: Tx, fromName: String, toName: String) {
        val title = "انتقال " + Money.fmt(out.amount - out.fee) + " تومان"
        var body = "از " + fromName + " به " + toName
        if (out.fee > 0) body += " · کارمزد " + Money.fmt(out.fee)
        post(c, out.id, title, body, out.status == "pending")
    }

    fun showSaved(c: Context, id: Long) {
        post(c, id, "تراکنش ثبت شد ✓", "برای دیدن جزئیات تراکنش بزنید", false)
    }

    fun unknown(c: Context, sender: String, r: SmsParser.Result) {
        val sign = if (r.type == "in") "+" else "-"
        val title = sign + Money.fmt(r.amount) + " تومان از فرستنده‌ی ناشناس"
        val body = sender + " · برای ثبت، این بانک رو از «افزودن بانک» اضافه کن"
        post(c, sender.hashCode().toLong() and 0x7fffffffL, title, body, false)
    }
}
