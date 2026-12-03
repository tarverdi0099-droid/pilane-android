
package ir.pilane.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class PilaneFirebaseMessagingService : FirebaseMessagingService() {

    companion object {
        private const val TAG = "PilaneFCM"
        private const val CHANNEL_ID = "pilane_notifications"
        private const val CHANNEL_NAME = "اعلان‌های پیلانه"
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)

        // توکن اختصاصی این دستگاه
        Log.d(TAG, "FCM Token: $token")

        // ثبت و ارسال توکن طبق ساختار فعلی اپلیکیشن
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)

        val title = message.data["title"]
            ?: message.notification?.title
            ?: "پیلانه"

        val body = message.data["body"]
            ?: message.notification?.body
            ?: "پیام جدیدی دریافت کردید."

        val targetUrl = message.data["url"]
            ?: message.data["link"]
            ?: "https://pilane.ir"

        // دریافت شناسه یکتای اعلان
        val notificationId = message.data["notification_id"]
            ?.toLongOrNull()
            ?.takeIf { it > 0L }

        showNotification(
            title = title,
            body = body,
            targetUrl = targetUrl,
            notificationId = notificationId
        )
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {

            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "اعلان‌های اپلیکیشن پیلانه"
                enableVibration(true)
            }

            val manager =
                getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            manager.createNotificationChannel(channel)
        }
    }

    private fun showNotification(
        title: String,
        body: String,
        targetUrl: String,
        notificationId: Long?
    ) {

        createNotificationChannel()

        // شناسه درخواست یکتا برای هر اعلان
        val requestCode = if (notificationId != null) {
            (notificationId % Int.MAX_VALUE).toInt()
        } else {
            System.currentTimeMillis().toInt()
        }

        val intent = Intent(this, MainActivity::class.java).apply {

            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP

            // لینک مقصد اعلان
            putExtra("notification_url", targetUrl)

            // شناسه اعلان برای ثبت کلیک
            if (notificationId != null) {
                putExtra("notification_id", notificationId)
            }
        }

        val pendingIntent = PendingIntent.getActivity(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }

        val notification = builder
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(
                Notification.BigTextStyle().bigText(body)
            )
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setPriority(Notification.PRIORITY_HIGH)
            .build()

        val manager =
            getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        manager.notify(
            requestCode,
            notification
        )
    }
}
