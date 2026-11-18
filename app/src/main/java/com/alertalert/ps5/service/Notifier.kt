package com.alertalert.ps5.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.alertalert.ps5.R
import com.alertalert.ps5.data.Settings
import com.alertalert.ps5.engine.AlertPolicy
import com.alertalert.ps5.engine.Verdict
import com.alertalert.ps5.model.Fulfillment
import com.alertalert.ps5.model.Offer
import com.alertalert.ps5.ui.MainActivity
import java.text.NumberFormat
import java.util.Locale

object Notifier {
    const val CHANNEL_RESTOCK = "restock_v1"
    const val CHANNEL_MONITOR = "monitor_v1"
    const val MONITOR_ID = 1

    private val money: NumberFormat = NumberFormat.getCurrencyInstance(Locale.CANADA)

    fun price(p: Double?): String = p?.let { money.format(it) } ?: "price not shown"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        val alarm = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_RESTOCK, "PS5 restock alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "A PS5 is in stock at base price"
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 600, 200, 600, 200, 1200)
                setSound(alarm, AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build())
                setBypassDnd(true)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_MONITOR, "Monitoring status", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shows while the app is watching for restocks"
                setShowBadge(false)
            },
        )
    }

    /** Set from settings so distances show in miles for US users. */
    @Volatile var useMiles: Boolean = false

    fun distance(km: Double): String =
        if (useMiles) String.format(java.util.Locale.US, "%.1f mi", km / 1.609) else String.format(java.util.Locale.US, "%.1f km", km)

    fun describe(o: Offer): String {
        val where = when (o.fulfillment) {
            Fulfillment.DELIVERY -> "Delivery"
            Fulfillment.PICKUP -> "Pickup at ${o.locationName ?: "store"}" +
                (o.distanceKm?.let { " (${distance(it)})" } ?: "")
        }
        return "${o.retailer} · $where · ${price(o.price)}"
    }

    fun restock(context: Context, offers: List<Offer>, settings: Settings) {
        useMiles = settings.region.usesMiles
        if (!canPost(context)) return
        val nm = NotificationManagerCompat.from(context)
        // One notification per product+retailer, pickup stores merged together.
        offers.groupBy { it.retailer to it.productId }.values.take(6).forEach { group ->
            val first = group.first()
            val model = first.model?.label ?: "PS5"
            val lines = group.sortedBy { it.distanceKm ?: 0.0 }.map(::describe)
            val unverified = group.all { AlertPolicy.verdict(it, settings) == Verdict.PRICE_UNKNOWN }
            val title = "IN STOCK: $model at ${first.retailer}" + if (unverified) " (check price)" else ""
            val open = PendingIntent.getActivity(
                context, first.key.hashCode(),
                Intent(Intent.ACTION_VIEW, Uri.parse(first.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val app = PendingIntent.getActivity(
                context, 7, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = NotificationCompat.Builder(context, CHANNEL_RESTOCK)
                .setSmallIcon(R.drawable.ic_stat_alert)
                .setContentTitle(title)
                .setContentText(lines.first())
                .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n") + "\n" + first.name))
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setContentIntent(open)
                .addAction(0, "Buy now", open)
                .addAction(0, "Open app", app)
                .build()
            nm.notify(first.key.hashCode(), n)
        }
    }

    fun test(context: Context, s: Settings) {
        restock(
            context,
            listOf(
                Offer("test", "Walmart", "test", "PlayStation 5 Pro Console (test alert)", com.alertalert.ps5.model.Ps5Model.PRO,
                    Fulfillment.PICKUP, true, s.msrpPro, true, s.region.walmartSearchUrl,
                    locationId = "test", locationName = "Walmart near ${s.place.ifEmpty { "you" }}", distanceKm = null),
            ),
            s,
        )
    }

    fun canPost(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun monitorNotification(context: Context, text: String): android.app.Notification {
        val app = PendingIntent.getActivity(
            context, 8, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            context, 9, Intent(context, MonitorService::class.java).setAction(MonitorService.ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(context, CHANNEL_MONITOR)
            .setSmallIcon(R.drawable.ic_stat_alert)
            .setContentTitle("Watching for PS5 restocks")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(app)
            .addAction(0, "Stop", stop)
            .build()
    }
}
