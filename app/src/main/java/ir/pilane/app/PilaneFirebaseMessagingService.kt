package ir.pilane.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.Log
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import java.net.HttpURLConnection
import java.net.URL

class PilaneFirebaseMessagingService : FirebaseMessagingService() {

    companion object {
        private const val TAG = "PilaneFCM"
        private const val CHANNEL_ID = "pilane_notifications"
        private const val CHANNEL_NAME = "اعلان‌های پیلانه"
        private const val MAX_IMAGE_BYTES = 5 * 1024 * 1024
        private const val CONNECT_TIMEOUT = 8000
        private const val READ_TIMEOUT = 10000
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)

        Log.d(TAG, "FCM Token updated")
        // ثبت و ارسال توکن طبق ساختار فعلی اپلیکیشن انجام می‌شود.
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)

        val data = message.data

        val title = data["title"]
            ?: message.notification?.title
            ?: "پیلانه"

        val body = data["body"]
            ?: message.notification?.body
            ?: "پیام جدیدی دریافت کردید."

        val targetUrl = safePilaneUrl(
            data["url"] ?: data["link"] ?: "https://pilane.ir"
        ) ?: "https://pilane.ir"

        val notificationId = data["notification_id"]
            ?.toLongOrNull()
            ?.takeIf { it > 0L }

        val imageUrl = data["image_url"]
            ?.takeIf { it.isNotBlank() }

        val button1Text = data["button1_text"]?.trim().orEmpty()
        val button1Url = safePilaneUrl(data["button1_url"])
        val button2Text = data["button2_text"]?.trim().orEmpty()
        val button2Url = safePilaneUrl(data["button2_url"])

        // تصویر به‌صورت محدود و فقط از دامنه امن سایت دریافت می‌شود.
        val imageBitmap = imageUrl?.let { downloadNotificationImage(it) }

        showNotification(
            title = title,
            body = body,
            targetUrl = targetUrl,
            notificationId = notificationId,
            imageBitmap = imageBitmap,
            button1Text = button1Text,
            button1Url = button1Url,
            button2Text = button2Text,
            button2Url = button2Url
        )
    }

    private fun safePilaneUrl(value: String?): String? {
        if (value.isNullOrBlank()) return null

        return try {
            val uri = Uri.parse(value.trim())
            val scheme = uri.scheme?.lowercase()
            val host = uri.host?.lowercase()

            if (scheme != "https" || host.isNullOrBlank()) {
                return null
            }

            if (host == "pilane.ir" ||
                host == "www.pilane.ir" ||
                host.endsWith(".pilane.ir")
            ) {
                uri.toString()
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun downloadNotificationImage(imageUrl: String): Bitmap? {
        val safeUrl = safePilaneUrl(imageUrl) ?: return null
        var connection: HttpURLConnection? = null

        return try {
            connection = (URL(safeUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT
                readTimeout = READ_TIMEOUT
                requestMethod = "GET"
                instanceFollowRedirects = false
                doInput = true
            }

            connection.connect()

            if (connection.responseCode !in 200..299) {
                return null
            }

            val contentLength = connection.contentLength
            if (contentLength > MAX_IMAGE_BYTES) {
                Log.w(TAG, "Notification image exceeds size limit")
                return null
            }

            val bytes = connection.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count == -1) break
                    total += count
                    if (total > MAX_IMAGE_BYTES) {
                        throw IllegalStateException("Image exceeds size limit")
                    }
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }

            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (e: Exception) {
            Log.w(TAG, "Could not load notification image", e)
            null
        } finally {
            connection?.disconnect()
        }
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
        notificationId: Long?,
        imageBitmap: Bitmap?,
        button1Text: String,
        button1Url: String?,
        button2Text: String,
        button2Url: String?
    ) {
        createNotificationChannel()

        val notificationTag = notificationId?.toString()
        val notificationCode = notificationId
            ?.rem(Int.MAX_VALUE.toLong())
            ?.toInt()
            ?: System.currentTimeMillis().toInt()

        val contentIntent = createNotificationPendingIntent(
            targetUrl = targetUrl,
            notificationId = notificationId,
            actionKey = "open",
            requestCode = notificationCode
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }

        builder
            // استفاده از آیکون فعلی خود اپلیکیشن
            .setSmallIcon(applicationInfo.icon)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(
                if (imageBitmap != null) {
                    Notification.BigPictureStyle()
                        .bigPicture(imageBitmap)
                        .setSummaryText(body)
                } else {
                    Notification.BigTextStyle().bigText(body)
                }
            )
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .setPriority(Notification.PRIORITY_HIGH)

        if (!button1Text.isBlank() && button1Url != null) {
            val intent = createNotificationPendingIntent(
                targetUrl = button1Url,
                notificationId = notificationId,
                actionKey = "button1",
                requestCode = notificationCode + 101
            )
            builder.addAction(0, button1Text.take(30), intent)
        }

        if (!button2Text.isBlank() && button2Url != null) {
            val intent = createNotificationPendingIntent(
                targetUrl = button2Url,
                notificationId = notificationId,
                actionKey = "button2",
                requestCode = notificationCode + 202
            )
            builder.addAction(0, button2Text.take(30), intent)
        }

        val notification = builder.build()

        val manager =
            getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        manager.notify(notificationTag, notificationCode, notification)
    }

    private fun createNotificationPendingIntent(
        targetUrl: String,
        notificationId: Long?,
        actionKey: String,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP

            putExtra("notification_url", targetUrl)
            putExtra("notification_action_key", actionKey)

            if (notificationId != null) {
                putExtra("notification_id", notificationId)
            }
        }

        return PendingIntent.getActivity(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
