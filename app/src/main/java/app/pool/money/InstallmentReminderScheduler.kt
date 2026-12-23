package app.pool.money

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import java.util.Calendar

/** Local reminders; Android may defer inexact alarms slightly during Doze. */
object InstallmentReminderScheduler {
    const val CHANNEL_ID = "installment_reminders"
    private const val ACTION_PREFIX = "app.pool.money.INSTALLMENT_REMINDER."

    fun ensureChannel(c: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            c.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "یادآوری اقساط", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "یادآوری سررسید و پرداخت اقساط"
                    enableVibration(true)
                }
            )
        }
    }

    private fun requestCode(id: Long, kind: Int): Int =
        ((id % 500_000_000L) * 4L + kind).toInt()

    private fun pendingIntent(c: Context, id: Long, dueTs: Long, kind: Int): PendingIntent {
        val intent = Intent(c, InstallmentReminderReceiver::class.java).apply {
            action = ACTION_PREFIX + kind
            data = Uri.parse("poolaam://installment/$id/$kind")
            putExtra("installment_id", id)
            putExtra("due_ts", dueTs)
            putExtra("reminder_kind", kind)
        }
        return PendingIntent.getBroadcast(c, requestCode(id, kind), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun cancelFor(c: Context, id: Long) {
        val alarm = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        for (kind in 0..2) {
            val pi = pendingIntent(c, id, 0L, kind)
            alarm.cancel(pi)
            pi.cancel()
        }
        val nm = c.getSystemService(NotificationManager::class.java)
        for (kind in 0..2) nm.cancel(notificationId(id, kind))
    }

    fun scheduleAll(c: Context) {
        ExtraDb.insts(c).forEach { scheduleFor(c, it.id) }
    }

    fun scheduleFor(c: Context, id: Long) {
        cancelFor(c, id)
        val inst = ExtraDb.insts(c).firstOrNull { it.id == id } ?: return
        if (!isInstallmentScheduleValid(inst) || !inst.active || inst.paidCount >= inst.totalCount) return
        val due = atNineLocal(inst.firstDueTs)
        val times = listOf(shiftLocalDays(due, -3), due, shiftLocalDays(due, 1))
        val enabled = listOf(inst.remindBefore, inst.remindDue, inst.remindAfter)
        val now = System.currentTimeMillis()
        val alarm = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        for (kind in 0..2) {
            if (enabled[kind] && times[kind] > now) {
                alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, times[kind],
                    pendingIntent(c, id, inst.firstDueTs, kind))
            }
        }
    }

    private fun atNineLocal(ts: Long): Long =
        Calendar.getInstance().apply {
            timeInMillis = ts
            set(Calendar.HOUR_OF_DAY, 9)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    private fun shiftLocalDays(ts: Long, days: Int): Long =
        Calendar.getInstance().apply {
            timeInMillis = ts
            add(Calendar.DAY_OF_YEAR, days)
        }.timeInMillis

    internal fun notificationId(id: Long, kind: Int): Int =
        ((id % 500_000_000L) * 3L + kind).toInt()

    internal fun showReminder(c: Context, inst: ExtraDb.Inst, kind: Int) {
        ensureChannel(c)
        val title = when (kind) {
            0 -> "یادآوری قسط · ۳ روز مانده"
            1 -> "امروز موعد پرداخت قسط است"
            else -> "قسط هنوز پرداخت نشده"
        }
        val body = "${inst.provider} · ${inst.title} · ${Money.fmt(inst.instAmount)} تومان"
        val openIntent = Intent(c, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra("open_installments", true)
        }
        val open = PendingIntent.getActivity(c, notificationId(inst.id, kind), openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(c, CHANNEL_ID)
            else Notification.Builder(c).setPriority(Notification.PRIORITY_HIGH)
        val notification = builder.setSmallIcon(android.R.drawable.stat_notify_more)
            .setContentTitle(title).setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(open).setAutoCancel(true).build()
        c.getSystemService(NotificationManager::class.java)
            .notify(notificationId(inst.id, kind), notification)
    }
}

class InstallmentReminderReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        val id = intent.getLongExtra("installment_id", -1L)
        val dueTs = intent.getLongExtra("due_ts", -1L)
        val kind = intent.getIntExtra("reminder_kind", -1)
        if (id < 0L || dueTs <= 0L || kind !in 0..2) return
        val inst = ExtraDb.insts(c).firstOrNull { it.id == id } ?: return
        // Editing or paying advances the due date, invalidating all older alarms.
        if (!isInstallmentScheduleValid(inst) || !inst.active || inst.firstDueTs != dueTs || inst.paidCount >= inst.totalCount) return
        val enabled = when (kind) {
            0 -> inst.remindBefore
            1 -> inst.remindDue
            else -> inst.remindAfter
        }
        if (enabled) InstallmentReminderScheduler.showReminder(c, inst, kind)
    }
}

class InstallmentReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED -> InstallmentReminderScheduler.scheduleAll(c)
        }
    }
}
