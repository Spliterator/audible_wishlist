package app.audiblewishlist

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.work.*
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val WORK = "check"
private const val CHANNEL = "news"
const val SHOW_NEWS = "news"

/** Checks the wishlist and the followed series twice a day while the app is closed. */
class CheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val alerts = (applicationContext as App).check()
        if (alerts.isNotEmpty()) tell(applicationContext, alerts)
        Result.success()
    } catch (error: SignInNeeded) {
        notify(applicationContext, 2, "Sign in to Audible again", listOf("Wishlist alerts are paused until you do."))
        stop(applicationContext)
        Result.success()
    } catch (error: IOException) {
        Result.retry()
    }

    companion object {
        fun start(context: Context) {
            val request = PeriodicWorkRequestBuilder<CheckWorker>(12, TimeUnit.HOURS).setInitialDelay(12, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun stop(context: Context) { WorkManager.getInstance(context).cancelUniqueWork(WORK) }
    }
}

/** One notification per check, however many books changed. */
fun tell(context: Context, alerts: List<Alert>) {
    if (alerts.size == 1) notify(context, 1, alerts[0].title, listOf(alerts[0].text))
    else notify(context, 1, "${alerts.size} wishlist books changed", alerts.map { "${it.title}: ${it.text}" })
}

/** A new book from a followed series. Each has a notification of its own, so the next check doesn't replace it. */
fun tellNew(context: Context, alert: Alert) = notify(context, 3, alert.title, listOf(alert.text), alert.asin)

private fun notify(context: Context, id: Int, title: String, lines: List<String>, tag: String? = null) {
    val manager = context.getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(NotificationChannel(CHANNEL, "Wishlist alerts", NotificationManager.IMPORTANCE_DEFAULT))
    val intent = Intent(context, MainActivity::class.java).putExtra(SHOW_NEWS, true)
    val open = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val style = if (lines.size == 1) Notification.BigTextStyle().bigText(lines[0]) else Notification.InboxStyle().also { box ->
        lines.take(6).forEach(box::addLine)
        if (lines.size > 6) box.setSummaryText("and ${lines.size - 6} more")
    }
    manager.notify(tag, id, Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(title).setContentText(lines.first()).setStyle(style).setContentIntent(open).setAutoCancel(true).build())
}
