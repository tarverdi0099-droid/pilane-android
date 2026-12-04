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
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

class PilaneFirebaseMessagingService : FirebaseMessagingService() {

    companion object {
        private const val TAG = "PilaneFCM"
        private const val CHANNEL_ID = "pilane_notifications"
        private const val CHANNEL_NAME = "اعلان‌های پیلانه"

        private const val MAX_IMAGE_BYTES = 5 * 1024 * 1024
        private const val CONNECT_TIMEOUT = 3000
        private const val READ_TIMEOUT = 3000

        private const val DEFAULT_TITLE = "پیلانه"
        private const val DEFAULT_BODY = "پیام جدیدی دریافت کردید."
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)

        Log.d(TAG, "FCM Token updated")

        // ثبت توکن مطابق ساختار فعلی اپلیکیشن انجام می‌شود.
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        android.os.Handler(android.os.Looper.getMainLooper()).post {
    android.widget.Toast.makeText(
        applicationContext,
        "پیام Firebase دریافت شد",
        android.widget.Toast.LENGTH_LONG
    ).show()
}

        try {
            val data = message.data

            val title = data["title"]
                ?.takeIf { it.isNotBlank() }
                ?: message.notification?.title
                ?: DEFAULT_TITLE

            val body = data["body"]
                ?.takeIf { it.isNotBlank() }
                ?: message.notification?.body
                ?: DEFAULT_BODY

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

            createNotificationChannel()

            // شناسه اعلان فقط یک بار ساخته می‌شود تا تصویر،
            // همان اعلان اولیه را به‌روزرسانی کند.
            val notificationCode = createNotificationCode(
                notificationId,
                message.messageId
            )

            // نمایش فوری اعلان متنی
            showNotification(
                title = title,
                body = body,
                targetUrl = targetUrl,
                notificationId = notificationId,
                notificationCode = notificationCode,
                imageBitmap = null,
                button1Text = button1Text,
                button1Url = button1Url,
                button2Text = button2Text,
                button2Url = button2Url
            )

            
// دریافت تصویر در پس‌زمینه
if (imageUrl != null) {

    Thread {
        try {
            val bitmap = downloadNotificationImage(imageUrl)

            if (bitmap != null) {
                showNotification(
                    title = title,
                    body = body,
                    targetUrl = targetUrl,
                    notificationId = notificationId,
                    notificationCode = notificationCode,
                    imageBitmap = bitmap,
                    button1Text = button1Text,
                    button1Url = button1Url,
                    button2Text = button2Text,
                    button2Url = button2Url
                )
            }

        } catch (e: Exception) {
            Log.e(
                TAG,
                "Could not update notification image",
                e
            )
        }
    }.start()
}


        } catch (e: Exception) {
            Log.e(TAG, "Error processing FCM message", e)
        }
    }

    private fun safePilaneUrl(value: String?): String? {

        if (value.isNullOrBlank()) return null

        return try {

            val uri = Uri.parse(value.trim())

            val scheme = uri.scheme?.lowercase()
            val host = uri.host?.lowercase()

            if (
                scheme == "https" &&
                !host.isNullOrBlank() &&
                uri.userInfo == null &&
                (uri.port == -1 || uri.port == 443) &&
                (
                    host == "pilane.ir" ||
                    host == "www.pilane.ir" ||
                    host.endsWith(".pilane.ir")
                )
            ) {
                uri.toString()
            } else {
                null
            }

        } catch (e: Exception) {
            Log.w(TAG, "Invalid notification URL", e)
            null
        }
    }

    private fun downloadNotificationImage(
        imageUrl: String
    ): Bitmap? {

        val safeUrl = safePilaneUrl(imageUrl) ?: return null

        var connection: HttpURLConnection? = null

        return try {

            connection = (URL(safeUrl).openConnection()
                    as HttpURLConnection).apply {

                connectTimeout = CONNECT_TIMEOUT
                readTimeout = READ_TIMEOUT
                requestMethod = "GET"
                instanceFollowRedirects = false
                doInput = true
                useCaches = false
            }

            connection.connect()

            if (connection.responseCode !in 200..299) {
                Log.w(TAG, "Image HTTP error: ${connection.responseCode}")
                return null
            }

            if (connection.contentLength > MAX_IMAGE_BYTES) {
                Log.w(TAG, "Image exceeds maximum size")
                return null
            }

            val bytes = connection.inputStream.use { input ->

                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8192)

                var total = 0

                while (true) {

                    val count = input.read(buffer)

                    if (count == -1) break

                    total += count

                    if (total > MAX_IMAGE_BYTES) {
                        throw IllegalStateException(
                            "Image exceeds size limit"
                        )
                    }

                    output.write(buffer, 0, count)
                }

                output.toByteArray()
            }

            BitmapFactory.decodeByteArray(
                bytes,
                0,
                bytes.size
            )

        } catch (e: Exception) {

            Log.w(TAG, "Could not download notification image", e)

            null

        } finally {
            connection?.disconnect()
        }
    }

    private fun createNotificationChannel() {

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {

            val manager =
                getSystemService(Context.NOTIFICATION_SERVICE)
                        as NotificationManager

            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {

                description = "اعلان‌های اپلیکیشن پیلانه"
                enableVibration(true)
            }

            manager.createNotificationChannel(channel)
        }
    }

    private fun resolveNotificationIcon(): Int {

        // ابتدا آیکون مخصوص اعلان بررسی می‌شود.
        val notificationIcon = resources.getIdentifier(
            "ic_stat_notification",
            "drawable",
            packageName
        )

        if (notificationIcon != 0) {
            return notificationIcon
        }

        // در صورت نبود آن، آیکون برنامه استفاده می‌شود.
        val appIcon = applicationInfo.icon

        if (appIcon != 0) {
            return appIcon
        }

        throw IllegalStateException(
            "Notification icon not found"
        )
    }

    private fun createNotificationCode(
        notificationId: Long?,
        messageId: String?
    ): Int {

        val base = notificationId
            ?.rem(Int.MAX_VALUE.toLong())
            ?.toInt()
            ?: (
                messageId?.hashCode()?.toLong()
                    ?: System.currentTimeMillis()
                ).rem(Int.MAX_VALUE.toLong()).toInt()

        return base.coerceAtLeast(1)
    }

    private fun showNotification(
        title: String,
        body: String,
        targetUrl: String,
        notificationId: Long?,
        notificationCode: Int,
        imageBitmap: Bitmap?,
        button1Text: String,
        button1Url: String?,
        button2Text: String,
        button2Url: String?
    ) {

        try {
            Log.d(TAG, "========== SHOW NOTIFICATION CALLED ==========")

            createNotificationChannel()

            val iconRes = resolveNotificationIcon()

            val notificationTag = notificationId?.toString()

            val contentIntent = createNotificationPendingIntent(
                targetUrl = targetUrl,
                notificationId = notificationId,
                actionKey = "open",
                requestCode = notificationCode
            )

            val builder = if (
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            ) {
                Notification.Builder(this, CHANNEL_ID)
            } else {
                Notification.Builder(this)
            }

            builder
                .setSmallIcon(iconRes)
                .setContentTitle(title)
                .setContentText(body)
                .setAutoCancel(true)
                .setContentIntent(contentIntent)
                .setPriority(Notification.PRIORITY_HIGH)

            // نمایش تصویر یا متن کامل
            if (imageBitmap != null) {

                builder.setStyle(
                    Notification.BigPictureStyle()
                        .bigPicture(imageBitmap)
                        .setSummaryText(body)
                )

            } else {

                builder.setStyle(
                    Notification.BigTextStyle().bigText(body)
                )
            }

            // دکمه اول
            if (
                button1Text.isNotBlank() &&
                button1Url != null
            ) {

                val intent = createNotificationPendingIntent(
                    targetUrl = button1Url,
                    notificationId = notificationId,
                    actionKey = "button1",
                    requestCode = createActionCode(
                        notificationCode,
                        101
                    )
                )

                builder.addAction(
                    iconRes,
                    button1Text.take(30),
                    intent
                )
            }

            // دکمه دوم
            if (
                button2Text.isNotBlank() &&
                button2Url != null
            ) {

                val intent = createNotificationPendingIntent(
                    targetUrl = button2Url,
                    notificationId = notificationId,
                    actionKey = "button2",
                    requestCode = createActionCode(
                        notificationCode,
                        202
                    )
                )

                builder.addAction(
                    iconRes,
                    button2Text.take(30),
                    intent
                )
            }

            val notification = builder.build()

            val manager =
                getSystemService(Context.NOTIFICATION_SERVICE)
                        as NotificationManager

            manager.notify(
                notificationTag,
                notificationCode,
                notification
            )
            android.os.Handler(android.os.Looper.getMainLooper()).post {
    android.widget.Toast.makeText(
        applicationContext,
        "اعلان با موفقیت به سیستم ارسال شد",
        android.widget.Toast.LENGTH_LONG
    ).show()
}

            Log.d(
                TAG,
                "Notification displayed: $notificationId"
            )

        } catch (e: Exception) {
            android.os.Handler(android.os.Looper.getMainLooper()).post {
    android.widget.Toast.makeText(
        applicationContext,
        "خطا در ساخت اعلان: ${e.message}",
        android.widget.Toast.LENGTH_LONG
    ).show()
}

            Log.e(TAG, "Could not display notification", e)
        }
    }

    private fun createActionCode(
        base: Int,
        offset: Int
    ): Int {

        return (base.toLong() + offset)
            .rem(Int.MAX_VALUE.toLong())
            .toInt()
            .coerceAtLeast(1)
    }

    private fun createNotificationPendingIntent(
        targetUrl: String,
        notificationId: Long?,
        actionKey: String,
        requestCode: Int
    ): PendingIntent {

        val intent = Intent(
            this,
            MainActivity::class.java
        ).apply {

            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP

            putExtra("notification_url", targetUrl)

            putExtra(
                "notification_action_key",
                actionKey
            )

            if (notificationId != null) {
                putExtra(
                    "notification_id",
                    notificationId
                )
            }
        }

        return PendingIntent.getActivity(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
        )
    }
}
