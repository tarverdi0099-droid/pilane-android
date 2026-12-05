package ir.pilane.app

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.URLUtil
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import android.app.DownloadManager
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.firebase.messaging.FirebaseMessaging
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import android.content.ComponentName

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var progressBar: ProgressBar
    private lateinit var rootLayout: FrameLayout

    private lateinit var offlineLayout: LinearLayout
    private lateinit var offlineMessage: TextView
    private lateinit var exitButton: Button

    private var fileUploadCallback:
        android.webkit.ValueCallback<Array<Uri>>? = null

    private val websiteUrl = "https://pilane.ir"
    private var currentUrl = websiteUrl

    private val filePickerRequest = 1001
    private val notificationPermissionRequest = 2001

    private val firebasePreferences =
        "pilane_firebase_preferences"

    private val firebaseTokenKey = "fcm_token"
    private val firebaseTokenCopiedKey = "fcm_token_copied"
    private val firebaseDeviceIdKey = "fcm_device_id"

    // صف پایدار کلیک اعلان‌ها
    private val notificationClickQueueKey = "pending_notification_clicks"
    private val clickQueueLock = Any()
    private val clickUploadInProgress = AtomicBoolean(false)
    private val clickTrackingUrl =
        "https://pilane.ir/track_fcm_notification_click.php"

    // آخرین توکن دریافت‌شده از Firebase
    private var latestFirebaseToken: String? = null

    // وضعیت خطای صفحه اصلی
    private var pageLoadFailed = false

    // ==========================================
    // کنترلر پخش موسیقی
    // ==========================================

    private var mediaController: MediaController? = null

    private var mediaControllerFuture:
        com.google.common.util.concurrent.ListenableFuture<MediaController>? = null

    // اطلاعات آهنگی که پیش از اتصال سرویس درخواست شده است
    private data class PendingTrack(
        val audioUrl: String,
        val title: String,
        val artist: String,
        val artworkUrl: String
    )

    private var pendingTrack: PendingTrack? = null

    // ارسال وضعیت و زمان پخش به WebView
    private val musicHandler = Handler(Looper.getMainLooper())

    private val musicUpdateRunnable = object : Runnable {
        override fun run() {
            sendPlayerStateToWeb()

            if (mediaController?.isPlaying == true) {
                musicHandler.postDelayed(this, 500)
            }
        }
    }

    // ==========================================
    // شروع Activity
    // ==========================================

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.WHITE
        window.navigationBarColor = Color.BLACK

        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR

        rootLayout = FrameLayout(this)

        webView = WebView(this)

        progressBar = ProgressBar(
            this,
            null,
            android.R.attr.progressBarStyleHorizontal
        )

        progressBar.max = 100

        rootLayout.addView(
            webView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        val progressParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            dp(5)
        )

        rootLayout.addView(progressBar, progressParams)

        createOfflinePage()

        setContentView(rootLayout)

        configureWebView()

        // اتصال به سرویس پخش موسیقی
        connectToMusicService()

        // دریافت توکن Firebase
        getFirebaseToken()

        // درخواست اجازه نمایش اعلان
        requestNotificationPermission()

        // بررسی لینک و شناسه اعلان هنگام اجرای اولیه اپ
        val notificationUrl = getNotificationTargetUrl(intent)
        val notificationId = getNotificationId(intent)

        queueNotificationClick(notificationId)
        intent?.removeExtra("notification_id")

        if (savedInstanceState == null) {

            val startUrl = notificationUrl ?: websiteUrl

            currentUrl = startUrl
            webView.loadUrl(startUrl)

        } else {

            webView.restoreState(savedInstanceState)

            currentUrl = webView.url ?: websiteUrl

            if (notificationUrl != null) {
                openNotificationUrl(notificationUrl)
            }
        }

        setupBackButton()
    }

    // ==========================================
    // دریافت توکن Firebase
    // ==========================================

    private fun getFirebaseToken() {

        FirebaseMessaging.getInstance().token
            .addOnCompleteListener { task ->

                if (!task.isSuccessful) {

                    android.util.Log.e(
                        "PilaneFCM",
                        "دریافت توکن Firebase ناموفق بود",
                        task.exception
                    )

                    Toast.makeText(
                        this,
                        "دریافت توکن Firebase ناموفق بود",
                        Toast.LENGTH_LONG
                    ).show()

                    return@addOnCompleteListener
                }

                val token = task.result ?: return@addOnCompleteListener

                latestFirebaseToken = token

                getSharedPreferences(
                    firebasePreferences,
                    Context.MODE_PRIVATE
                ).edit()
                    .putString(firebaseTokenKey, token)
                    .apply()

                android.util.Log.d(
                    "PilaneFCM",
                    "FCM Token received successfully"
                )

                registerFirebaseTokenWithServer()

                showFirebaseTokenDialog(token)
            }
    }

    // ==========================================
    // ساخت یا دریافت شناسه ثابت دستگاه
    // ==========================================

    private fun getOrCreateDeviceId(): String {

        val preferences = getSharedPreferences(
            firebasePreferences,
            Context.MODE_PRIVATE
        )

        val savedDeviceId =
            preferences.getString(firebaseDeviceIdKey, null)

        if (!savedDeviceId.isNullOrBlank()) {
            return savedDeviceId
        }

        val newDeviceId =
            UUID.randomUUID().toString().replace("-", "")

        preferences.edit()
            .putString(firebaseDeviceIdKey, newDeviceId)
            .apply()

        return newDeviceId
    }

    // ==========================================
    // نام دستگاه
    // ==========================================

    private fun getDeviceName(): String {

        val manufacturer = Build.MANUFACTURER
            ?.trim()
            .orEmpty()

        val model = Build.MODEL
            ?.trim()
            .orEmpty()

        return "$manufacturer $model"
            .trim()
            .take(150)
    }

    // ==========================================
    // ارسال خودکار توکن به سرور PHP
    // ==========================================

    @SuppressLint("SetJavaScriptEnabled")
    private fun registerFirebaseTokenWithServer() {

        val token = latestFirebaseToken ?: return

        if (!::webView.isInitialized) return
        if (webView.url.isNullOrBlank()) return

        val currentUri = try {
            Uri.parse(webView.url)
        } catch (e: Exception) {
            return
        }

        val host = currentUri.host?.lowercase() ?: return

        val isTrustedDomain =
            currentUri.scheme == "https" &&
                (
                    host == "pilane.ir" ||
                    host.endsWith(".pilane.ir")
                )

        if (!isTrustedDomain) return

        val deviceId = getOrCreateDeviceId()
        val deviceName = getDeviceName()

        try {

            val payload = JSONObject().apply {
                put("fcm_token", token)
                put("device_id", deviceId)
                put("device_name", deviceName)
            }

            val safePayload = JSONObject.quote(payload.toString())

            val javascript = """
                (function() {

                    fetch('/register_fcm_token.php', {
                        method: 'POST',
                        credentials: 'include',
                        headers: {
                            'Content-Type': 'application/json'
                        },
                        body: $safePayload
                    })

                    .then(function(response) {
                        return response.json().then(function(data) {
                            return {
                                status: response.status,
                                data: data
                            };
                        });
                    })

                    .then(function(result) {

                        if (
                            result.status >= 200 &&
                            result.status < 300 &&
                            result.data &&
                            result.data.ok === true
                        ) {

                            console.log(
                                'Pilane FCM device registered successfully',
                                result.data
                            );

                        } else {

                            console.error(
                                'Pilane FCM registration failed',
                                result
                            );
                        }
                    })

                    .catch(function(error) {

                        console.error(
                            'Pilane FCM registration request error',
                            error
                        );
                    });

                })();
            """.trimIndent()

            webView.evaluateJavascript(javascript, null)

            android.util.Log.d(
                "PilaneFCM",
                "FCM registration request sent to website"
            )

        } catch (e: Exception) {

            android.util.Log.e(
                "PilaneFCM",
                "Error preparing FCM registration request",
                e
            )
        }
    }

    // ==========================================
    // نمایش پنجره توکن Firebase
    // ==========================================

    private fun showFirebaseTokenDialog(token: String) {

        val preferences = getSharedPreferences(
            firebasePreferences,
            Context.MODE_PRIVATE
        )

        if (
            preferences.getBoolean(
                firebaseTokenCopiedKey,
                false
            )
        ) {
            return
        }

        val tokenText = TextView(this).apply {

            text = token
            textSize = 12f
            setTextColor(Color.rgb(35, 35, 35))

            setTextIsSelectable(true)

            setPadding(
                dp(16),
                dp(14),
                dp(16),
                dp(14)
            )

            textDirection = View.TEXT_DIRECTION_LTR
            gravity = Gravity.CENTER_VERTICAL

            background = GradientDrawable().apply {
                setColor(Color.rgb(245, 245, 250))
                cornerRadius = dp(12).toFloat()
                setStroke(
                    dp(1),
                    Color.rgb(220, 220, 230)
                )
            }
        }

        val container = LinearLayout(this).apply {

            orientation = LinearLayout.VERTICAL

            setPadding(
                dp(20),
                dp(10),
                dp(20),
                dp(5)
            )

            addView(
                tokenText,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        val dialog = android.app.AlertDialog.Builder(this)
            .setTitle("توکن Firebase گوشی")
            .setMessage(
                "این کد شناسه اختصاصی دستگاه شماست. برای اتصال به سرور پیلانه آن را کپی کنید."
            )
            .setView(container)
            .setPositiveButton("کپی توکن", null)
            .setNegativeButton("بعداً", null)
            .setCancelable(true)
            .create()

        dialog.setOnShowListener {

            dialog.getButton(
                android.app.AlertDialog.BUTTON_POSITIVE
            ).setOnClickListener {

                try {

                    val clipboard =
                        getSystemService(Context.CLIPBOARD_SERVICE)
                            as android.content.ClipboardManager

                    clipboard.setPrimaryClip(
                        android.content.ClipData.newPlainText(
                            "Pilane FCM Token",
                            token
                        )
                    )

                    preferences.edit()
                        .putBoolean(
                            firebaseTokenCopiedKey,
                            true
                        )
                        .apply()

                    Toast.makeText(
                        this,
                        "توکن با موفقیت کپی شد",
                        Toast.LENGTH_LONG
                    ).show()

                    dialog.dismiss()

                } catch (e: Exception) {

                    Toast.makeText(
                        this,
                        "کپی توکن انجام نشد",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        dialog.show()
    }

    // ==========================================
    // درخواست مجوز اعلان اندروید 13 به بالا
    // ==========================================

    private fun requestNotificationPermission() {

        if (Build.VERSION.SDK_INT >= 33) {

            if (
                checkSelfPermission(
                    android.Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {

                requestPermissions(
                    arrayOf(
                        android.Manifest.permission.POST_NOTIFICATIONS
                    ),
                    notificationPermissionRequest
                )
            }
        }
    }

    // ==========================================
    // مدیریت پاسخ مجوز اعلان
    // ==========================================

    @Deprecated("Deprecated in Android API")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {

        super.onRequestPermissionsResult(
            requestCode,
            permissions,
            grantResults
        )

        if (requestCode == notificationPermissionRequest) {

            if (
                grantResults.isNotEmpty() &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED
            ) {

                Toast.makeText(
                    this,
                    "اعلان‌های پیلانه فعال شدند",
                    Toast.LENGTH_SHORT
                ).show()

            } else {

                android.util.Log.d(
                    "PilaneFCM",
                    "Notification permission denied"
                )
            }
        }
    }

    // ==========================================
    // دریافت شناسه اعلان از Intent
    // ==========================================

    private fun getNotificationId(sourceIntent: Intent?): Long? {

        if (sourceIntent == null) return null

        val stringValue = try {
            sourceIntent.getStringExtra("notification_id")
        } catch (e: Exception) {
            null
        }

        val fromString = stringValue
            ?.trim()
            ?.toLongOrNull()
            ?.takeIf { it > 0L }

        if (fromString != null) return fromString

        val fromLong = try {
            sourceIntent.getLongExtra("notification_id", -1L)
        } catch (e: Exception) {
            -1L
        }

        return fromLong.takeIf { it > 0L }
    }

    // ==========================================
    // افزودن کلیک به صف پایدار
    // ==========================================

    private fun queueNotificationClick(notificationId: Long?) {

        if (notificationId == null || notificationId <= 0L) return

        synchronized(clickQueueLock) {

            val preferences = getSharedPreferences(
                firebasePreferences,
                Context.MODE_PRIVATE
            )

            val savedQueue = preferences.getString(
                notificationClickQueueKey,
                "[]"
            )

            val queue = try {
                JSONArray(savedQueue ?: "[]")
            } catch (e: Exception) {
                JSONArray()
            }

            queue.put(notificationId)

            preferences.edit()
                .putString(notificationClickQueueKey, queue.toString())
                .apply()
        }

        android.util.Log.d(
            "PilaneFCM",
            "Notification click queued: $notificationId"
        )

        processPendingNotificationClicks()
    }

    // ==========================================
    // خواندن اولین کلیک منتظر ارسال
    // ==========================================

    private fun getFirstPendingNotificationClick(): Long? {

        synchronized(clickQueueLock) {

            val preferences = getSharedPreferences(
                firebasePreferences,
                Context.MODE_PRIVATE
            )

            val savedQueue = preferences.getString(
                notificationClickQueueKey,
                "[]"
            )

            val queue = try {
                JSONArray(savedQueue ?: "[]")
            } catch (e: Exception) {
                JSONArray()
            }

            if (queue.length() == 0) return null

            val notificationId = queue.optLong(0, -1L)

            return notificationId.takeIf { it > 0L }
        }
    }

    // ==========================================
    // حذف اولین رویداد ارسال‌شده
    // ==========================================

    private fun removeFirstPendingNotificationClick(notificationId: Long) {

        synchronized(clickQueueLock) {

            val preferences = getSharedPreferences(
                firebasePreferences,
                Context.MODE_PRIVATE
            )

            val savedQueue = preferences.getString(
                notificationClickQueueKey,
                "[]"
            )

            val oldQueue = try {
                JSONArray(savedQueue ?: "[]")
            } catch (e: Exception) {
                JSONArray()
            }

            val newQueue = JSONArray()
            var removed = false

            for (index in 0 until oldQueue.length()) {

                val currentId = oldQueue.optLong(index, -1L)

                if (!removed && currentId == notificationId) {
                    removed = true
                    continue
                }

                if (currentId > 0L) {
                    newQueue.put(currentId)
                }
            }

            preferences.edit()
                .putString(notificationClickQueueKey, newQueue.toString())
                .apply()
        }
    }

    // ==========================================
    // ارسال یک کلیک به سرور
    // ==========================================

    private fun sendNotificationClickToServer(
        notificationId: Long
    ): Boolean {

        var connection: HttpURLConnection? = null

        return try {

            val payload = JSONObject().apply {
                put("notification_id", notificationId)
                put("device_id", getOrCreateDeviceId())
            }

            connection = (URL(clickTrackingUrl).openConnection()
                as HttpURLConnection).apply {

                requestMethod = "POST"
                connectTimeout = 15000
                readTimeout = 15000
                doOutput = true
                useCaches = false
                setRequestProperty(
                    "Content-Type",
                    "application/json; charset=utf-8"
                )
                setRequestProperty("Accept", "application/json")
            }

            connection.outputStream.use { output ->
                output.write(payload.toString().toByteArray(Charsets.UTF_8))
                output.flush()
            }

            val statusCode = connection.responseCode

            val responseText = (
                if (statusCode in 200..299) {
                    connection.inputStream
                } else {
                    connection.errorStream
                }
            )?.bufferedReader(Charsets.UTF_8)?.use {
                it.readText()
            }.orEmpty()

            val responseOk = try {
                JSONObject(responseText).optBoolean("ok", false)
            } catch (e: Exception) {
                false
            }

            val success = statusCode in 200..299 && responseOk

            if (success) {
                android.util.Log.d(
                    "PilaneFCM",
                    "Notification click sent: $notificationId"
                )
            } else {
                android.util.Log.w(
                    "PilaneFCM",
                    "Notification click upload failed. HTTP $statusCode; response=$responseText"
                )
            }

            success

        } catch (e: Exception) {

            android.util.Log.e(
                "PilaneFCM",
                "Error sending notification click: $notificationId",
                e
            )

            false

        } finally {
            connection?.disconnect()
        }
    }

    // ==========================================
    // پردازش صف کلیک‌ها در پس‌زمینه
    // ==========================================

    private fun processPendingNotificationClicks() {

        if (!clickUploadInProgress.compareAndSet(false, true)) {
            return
        }

        Thread {

            var uploadFailed = false

            try {

                while (true) {

                    val notificationId =
                        getFirstPendingNotificationClick() ?: break

                    val sent = sendNotificationClickToServer(notificationId)

                    if (!sent) {
                        uploadFailed = true
                        break
                    }

                    removeFirstPendingNotificationClick(notificationId)
                }

            } finally {

                clickUploadInProgress.set(false)

                if (
                    !uploadFailed &&
                    getFirstPendingNotificationClick() != null
                ) {
                    processPendingNotificationClicks()
                }
            }

        }.start()
    }

    // ==========================================
    // دریافت لینک اختصاصی اعلان
    // ==========================================

    private fun getNotificationTargetUrl(
        sourceIntent: Intent?
    ): String? {

        if (sourceIntent == null) return null

        val possibleKeys = arrayOf(
            "notification_url",
            "url",
            "link"
        )

        for (key in possibleKeys) {

            val value = try {
                sourceIntent.getStringExtra(key)
            } catch (e: Exception) {
                null
            }

            if (!value.isNullOrBlank()) {

                val validatedUrl = validateNotificationUrl(value)

                if (validatedUrl != null) {
                    return validatedUrl
                }
            }
        }

        return null
    }

    // ==========================================
    // اعتبارسنجی لینک اعلان
    // ==========================================

    private fun validateNotificationUrl(
        value: String
    ): String? {

        return try {

            val uri = Uri.parse(value.trim())

            val host = uri.host?.lowercase() ?: return null

            val isValidHost =
                host == "pilane.ir" ||
                    host.endsWith(".pilane.ir")

            if (
                uri.scheme == "https" &&
                isValidHost &&
                uri.userInfo == null
            ) {
                uri.toString()
            } else {
                null
            }

        } catch (e: Exception) {
            null
        }
    }

    // ==========================================
    // باز کردن لینک اعلان در WebView
    // ==========================================

    private fun openNotificationUrl(url: String) {

        val safeUrl = validateNotificationUrl(url) ?: return

        runOnUiThread {

            pageLoadFailed = false

            offlineLayout.visibility = View.GONE
            webView.visibility = View.VISIBLE

            progressBar.visibility = View.VISIBLE
            progressBar.progress = 0

            currentUrl = safeUrl

            webView.loadUrl(safeUrl)
        }
    }

    // ==========================================
    // دریافت اعلان هنگام باز بودن اپ
    // ==========================================

    override fun onNewIntent(intent: Intent) {

        super.onNewIntent(intent)

        setIntent(intent)

        val notificationId = getNotificationId(intent)

        queueNotificationClick(notificationId)
        intent.removeExtra("notification_id")

        val notificationUrl = getNotificationTargetUrl(intent)

        if (notificationUrl != null) {
            openNotificationUrl(notificationUrl)
        }
    }

    override fun onResume() {
        super.onResume()
        processPendingNotificationClicks()
        sendPlayerStateToWeb()
    }

    // ==========================================
    // اتصال به سرویس پخش موسیقی
    // ==========================================

    private fun connectToMusicService() {

        val sessionToken = SessionToken(
            this,
            ComponentName(
                this,
                MusicPlaybackService::class.java
            )
        )

        val controllerFuture =
            MediaController.Builder(this, sessionToken)
                .buildAsync()

        mediaControllerFuture = controllerFuture

        controllerFuture.addListener({

            try {

                val controller = controllerFuture.get()

                mediaController = controller

                controller.addListener(object : Player.Listener {

                    override fun onIsPlayingChanged(isPlaying: Boolean) {

                        sendPlayerStateToWeb()

                        musicHandler.removeCallbacks(
                            musicUpdateRunnable
                        )

                        if (isPlaying) {
                            musicHandler.post(musicUpdateRunnable)
                        }
                    }

                    override fun onPlaybackStateChanged(
                        playbackState: Int
                    ) {
                        sendPlayerStateToWeb()
                    }

                    override fun onMediaItemTransition(
                        mediaItem: MediaItem?,
                        reason: Int
                    ) {
                        sendPlayerStateToWeb()
                    }

                    override fun onPlayerError(
                        error: androidx.media3.common.PlaybackException
                    ) {

                        android.util.Log.e(
                            "PilaneMusic",
                            "Player error",
                            error
                        )

                        sendPlayerStateToWeb()
                    }
                })

                android.util.Log.d(
                    "PilaneMusic",
                    "Music service connected successfully"
                )

                // اجرای درخواست پخش منتظرمانده
                pendingTrack?.let { track ->

                    pendingTrack = null

                    playNativeTrack(
                        track.audioUrl,
                        track.title,
                        track.artist,
                        track.artworkUrl
                    )
                }

                sendPlayerStateToWeb()

            } catch (e: Exception) {

                android.util.Log.e(
                    "PilaneMusic",
                    "Music service connection failed",
                    e
                )
            }

        }, { command ->
            runOnUiThread(command)
        })
    }

    // ==========================================
    // شروع پخش واقعی با ExoPlayer
    // ==========================================

    private fun playNativeTrack(
        audioUrl: String,
        title: String,
        artist: String,
        artworkUrl: String
    ) {

        val controller = mediaController

        if (controller == null) {

            pendingTrack = PendingTrack(
                audioUrl,
                title,
                artist,
                artworkUrl
            )

            return
        }

        try {

            val audioUri = Uri.parse(audioUrl)

            if (
                audioUri.scheme != "https" ||
                audioUri.host.isNullOrBlank()
            ) {
                return
            }

            val artworkUri = try {

                Uri.parse(artworkUrl).takeIf {
                    it.scheme == "https"
                }

            } catch (e: Exception) {
                null
            }

            val metadata = MediaMetadata.Builder()
                .setTitle(title.take(200))
                .setArtist(artist.take(200))
                .setArtworkUri(artworkUri)
                .build()

            val mediaItem = MediaItem.Builder()
                .setUri(audioUri)
                .setMediaMetadata(metadata)
                .build()

            controller.setMediaItem(mediaItem)
            controller.prepare()
            controller.play()

            android.util.Log.d(
                "PilaneMusic",
                "Native playback started: $title"
            )

        } catch (e: Exception) {

            android.util.Log.e(
                "PilaneMusic",
                "Native playback error",
                e
            )
        }
    }

    // ==========================================
    // ارسال وضعیت پخش به سایت
    // ==========================================

    private fun sendPlayerStateToWeb() {

        if (!::webView.isInitialized) return

        val controller = mediaController ?: return

        if (webView.url.isNullOrBlank()) return

        val currentUri = try {
            Uri.parse(webView.url)
        } catch (e: Exception) {
            return
        }

        val host = currentUri.host?.lowercase() ?: return

        if (
            currentUri.scheme != "https" ||
            (host != "pilane.ir" && !host.endsWith(".pilane.ir"))
        ) {
            return
        }

        val mediaItem = controller.currentMediaItem

        val data = JSONObject().apply {
            put("playing", controller.isPlaying)

            put(
                "position",
                controller.currentPosition.coerceAtLeast(0L)
            )

            put(
                "duration",
                controller.duration.takeIf { it >= 0L } ?: 0L
            )

            put(
                "buffered",
                controller.bufferedPosition.coerceAtLeast(0L)
            )

            put("state", controller.playbackState)

            put(
                "title",
                mediaItem?.mediaMetadata?.title?.toString() ?: ""
            )

            put(
                "artist",
                mediaItem?.mediaMetadata?.artist?.toString() ?: ""
            )
        }

        val javascript = """
            if (
                window.PilaneNative &&
                typeof window.PilaneNative.onPlayerUpdate === 'function'
            ) {
                window.PilaneNative.onPlayerUpdate($data);
            }
        """.trimIndent()

        webView.post {

            if (!isFinishing && !isDestroyed) {
                webView.evaluateJavascript(javascript, null)
            }
        }
    }

    // ==========================================
    // پل ارتباطی JavaScript سایت با اندروید
    // ==========================================

    private inner class PilaneMusicBridge {

        // بررسی دامنه مجاز
        private fun isTrustedPage(): Boolean {

            return try {

                val uri = Uri.parse(webView.url ?: return false)
                val host = uri.host?.lowercase() ?: return false

                uri.scheme == "https" &&
                    (
                        host == "pilane.ir" ||
                            host.endsWith(".pilane.ir")
                    )

            } catch (e: Exception) {
                false
            }
        }

        // شروع پخش آهنگ
        @JavascriptInterface
        fun play(
            audioUrl: String,
            title: String,
            artist: String,
            artworkUrl: String
        ) {

            if (!isTrustedPage()) return

            val audioUri = try {
                Uri.parse(audioUrl)
            } catch (e: Exception) {
                return
            }

            if (
                audioUri.scheme != "https" ||
                audioUri.host.isNullOrBlank()
            ) {
                return
            }

            runOnUiThread {

                playNativeTrack(
                    audioUri.toString(),
                    title,
                    artist,
                    artworkUrl
                )
            }
        }

        // توقف پخش
        @JavascriptInterface
        fun pause() {

            if (!isTrustedPage()) return

            runOnUiThread {
                mediaController?.pause()
            }
        }

        // ادامه پخش
        @JavascriptInterface
        fun resume() {

            if (!isTrustedPage()) return

            runOnUiThread {
                mediaController?.play()
            }
        }

        // تغییر موقعیت پخش
        @JavascriptInterface
        fun seekTo(positionMs: Long) {

            if (!isTrustedPage()) return

            runOnUiThread {
                mediaController?.seekTo(
                    positionMs.coerceAtLeast(0L)
                )
            }
        }

        // توقف کامل
        @JavascriptInterface
        fun stop() {

            if (!isTrustedPage()) return

            runOnUiThread {
                pendingTrack = null
                mediaController?.stop()
            }
        }
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    // ==========================================
    // صفحه اختصاصی قطع اینترنت
    // ==========================================

    private fun createOfflinePage() {

        offlineLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER

            setPadding(
                dp(30),
                dp(30),
                dp(30),
                dp(30)
            )

            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    Color.rgb(24, 17, 57),
                    Color.rgb(48, 29, 91),
                    Color.rgb(26, 20, 55)
                )
            )
        }

        val icon = TextView(this).apply {
            text = "📡"
            textSize = 48f
            gravity = Gravity.CENTER

            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(35, 255, 255, 255))
                setStroke(
                    dp(1),
                    Color.argb(70, 255, 255, 255)
                )
            }

            layoutParams = LinearLayout.LayoutParams(
                dp(120),
                dp(120)
            ).apply {
                bottomMargin = dp(30)
            }
        }

        val title = TextView(this).apply {
            text = "اتصال به اینترنت برقرار نیست"
            textSize = 21f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)

            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(15)
            }
        }

        offlineMessage = TextView(this).apply {
            text =
                "برای استفاده از پیلانه، اتصال اینترنت خود را بررسی کنید و پس از اتصال دوباره وارد اپلیکیشن شوید."

            textSize = 14f
            setTextColor(Color.rgb(215, 209, 235))
            gravity = Gravity.CENTER
            setLineSpacing(dp(5).toFloat(), 1f)

            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(35)
            }
        }

        exitButton = Button(this).apply {
            text = "خروج از اپلیکیشن"
            textSize = 16f
            isAllCaps = false
            setTextColor(Color.WHITE)

            background = GradientDrawable().apply {
                setColor(Color.rgb(190, 55, 75))
                cornerRadius = dp(16).toFloat()
            }

            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(55)
            )

            setOnClickListener {
                showExitConfirmation()
            }
        }

        val footer = TextView(this).apply {
            text = "PILANE"
            textSize = 13f
            setTextColor(Color.argb(150, 255, 255, 255))
            gravity = Gravity.CENTER

            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(45)
            }
        }

        offlineLayout.addView(icon)
        offlineLayout.addView(title)
        offlineLayout.addView(offlineMessage)
        offlineLayout.addView(exitButton)
        offlineLayout.addView(footer)

        offlineLayout.visibility = View.GONE

        rootLayout.addView(
            offlineLayout,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }

    // ==========================================
    // بررسی وضعیت اینترنت
    // ==========================================

    private fun isInternetAvailable(): Boolean {

        val connectivityManager =
            getSystemService(Context.CONNECTIVITY_SERVICE)
                as ConnectivityManager

        val network =
            connectivityManager.activeNetwork ?: return false

        val capabilities =
            connectivityManager.getNetworkCapabilities(network)
                ?: return false

        return capabilities.hasCapability(
            NetworkCapabilities.NET_CAPABILITY_INTERNET
        ) && capabilities.hasCapability(
            NetworkCapabilities.NET_CAPABILITY_VALIDATED
        )
    }

    // ==========================================
    // نمایش صفحه خطای اختصاصی
    // ==========================================

    private fun showOfflinePage() {

        runOnUiThread {

            if (pageLoadFailed) return@runOnUiThread

            pageLoadFailed = true

            webView.stopLoading()
            webView.visibility = View.GONE

            progressBar.visibility = View.GONE

            offlineMessage.text =
                "اتصال اینترنت برقرار نیست. لطفاً اینترنت خود را بررسی کنید و پس از اتصال دوباره وارد اپلیکیشن شوید."

            exitButton.text = "خروج از اپلیکیشن"
            exitButton.isEnabled = true

            offlineLayout.visibility = View.VISIBLE
            offlineLayout.bringToFront()
        }
    }

    // ==========================================
    // تنظیمات WebView
    // ==========================================

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView() {

        val settings = webView.settings

        // فعال‌سازی پل ارتباطی JavaScript
        webView.addJavascriptInterface(
            PilaneMusicBridge(),
            "PilaneMusic"
        )

        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true

        settings.mediaPlaybackRequiresUserGesture = false

        settings.loadsImagesAutomatically = true
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.setSupportMultipleWindows(false)

        settings.cacheMode = WebSettings.LOAD_DEFAULT
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true

        settings.allowFileAccess = false
        settings.allowContentAccess = true

        settings.mixedContentMode =
            WebSettings.MIXED_CONTENT_NEVER_ALLOW

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }

        webView.webViewClient = object : WebViewClient() {

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {

                val uri = request.url
                val host = uri.host?.lowercase() ?: ""

                val isInternal =
                    uri.scheme == "https" &&
                        (
                            host == "pilane.ir" ||
                                host.endsWith(".pilane.ir")
                        )

                if (isInternal) {
                    return false
                }

                try {
                    startActivity(
                        Intent(Intent.ACTION_VIEW, uri)
                    )
                } catch (e: Exception) {

                    Toast.makeText(
                        this@MainActivity,
                        "امکان باز کردن این لینک وجود ندارد",
                        Toast.LENGTH_SHORT
                    ).show()
                }

                return true
            }

            override fun onPageStarted(
                view: WebView,
                url: String?,
                favicon: android.graphics.Bitmap?
            ) {

                if (pageLoadFailed) return

                if (!url.isNullOrBlank()) {
                    currentUrl = url
                }

                progressBar.visibility = View.VISIBLE
                progressBar.progress = 0
            }

            override fun onPageFinished(
                view: WebView,
                url: String?
            ) {

                CookieManager.getInstance().flush()

                if (pageLoadFailed) return

                progressBar.visibility = View.GONE

                offlineLayout.visibility = View.GONE
                webView.visibility = View.VISIBLE

                registerFirebaseTokenWithServer()

                // ارسال وضعیت فعلی آهنگ پس از بارگذاری صفحه
                sendPlayerStateToWeb()
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError
            ) {

                if (request.isForMainFrame) {
                    showOfflinePage()
                }
            }

            override fun onReceivedHttpError(
                view: WebView,
                request: WebResourceRequest,
                errorResponse: android.webkit.WebResourceResponse
            ) {

                if (
                    request.isForMainFrame &&
                    errorResponse.statusCode >= 500
                ) {
                    showOfflinePage()
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {

            override fun onProgressChanged(
                view: WebView,
                newProgress: Int
            ) {

                if (pageLoadFailed) return

                progressBar.progress = newProgress

                progressBar.visibility =
                    if (newProgress >= 100) {
                        View.GONE
                    } else {
                        View.VISIBLE
                    }
            }

            override fun onShowFileChooser(
                webView: WebView,
                callback: android.webkit.ValueCallback<Array<Uri>>,
                params: FileChooserParams
            ): Boolean {

                fileUploadCallback?.onReceiveValue(null)
                fileUploadCallback = callback

                val intent = Intent(
                    Intent.ACTION_GET_CONTENT
                ).apply {

                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"

                    if (
                        params.mode ==
                        FileChooserParams.MODE_OPEN_MULTIPLE
                    ) {
                        putExtra(
                            Intent.EXTRA_ALLOW_MULTIPLE,
                            true
                        )
                    }
                }

                return try {

                    startActivityForResult(
                        Intent.createChooser(
                            intent,
                            "انتخاب فایل"
                        ),
                        filePickerRequest
                    )

                    true

                } catch (e: Exception) {

                    fileUploadCallback = null
                    false
                }
            }
        }

        // ==========================================
        // مدیریت دانلود فایل‌ها در WebView
        // ==========================================

        webView.setDownloadListener {
            url,
            userAgent,
            contentDisposition,
            mimeType,
            contentLength ->

            try {

                if (url.isNullOrBlank()) {

                    Toast.makeText(
                        this@MainActivity,
                        "لینک دانلود معتبر نیست",
                        Toast.LENGTH_SHORT
                    ).show()

                    return@setDownloadListener
                }

                val downloadUri = Uri.parse(url)

                if (
                    downloadUri.scheme != "https" &&
                    downloadUri.scheme != "http"
                ) {

                    Toast.makeText(
                        this@MainActivity,
                        "آدرس دانلود معتبر نیست",
                        Toast.LENGTH_SHORT
                    ).show()

                    return@setDownloadListener
                }

                // دریافت نام اصلی آهنگ از سایت
                val requestedFileName =
                    downloadUri.getQueryParameter("download_name")

                var fileName = if (!requestedFileName.isNullOrBlank()) {
                    requestedFileName
                } else {
                    URLUtil.guessFileName(
                        url,
                        contentDisposition,
                        mimeType
                    )
                }

                // پاک‌سازی کاراکترهای غیرمجاز
                fileName = fileName
                    .replace(Regex("""[\\/:*?"<>|\p{Cc}]"""), "-")
                    .replace(Regex("""\s+"""), " ")
                    .trim()
                    .trim('.', ' ')

                if (fileName.isBlank()) {
                    fileName = "pilane_download"
                }

                fileName = fileName
                    .removeSuffix(".mp3")
                    .removeSuffix(".MP3") + ".mp3"

                // دریافت کوکی نشست کاربر
                val cookies = CookieManager
                    .getInstance()
                    .getCookie(url)

                val request =
                    DownloadManager.Request(downloadUri)

                request.setTitle(fileName)
                request.setDescription(
                    "در حال دانلود از پیلانه"
                )

                request.setNotificationVisibility(
                    DownloadManager.Request
                        .VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                )

                request.setAllowedOverMetered(true)
                request.setAllowedOverRoaming(false)

                if (!userAgent.isNullOrBlank()) {

                    request.addRequestHeader(
                        "User-Agent",
                        userAgent
                    )
                }

                if (!cookies.isNullOrBlank()) {

                    request.addRequestHeader(
                        "Cookie",
                        cookies
                    )
                }

                if (!mimeType.isNullOrBlank()) {
                    request.setMimeType(mimeType)
                }

                request.setDestinationInExternalPublicDir(
                    Environment.DIRECTORY_DOWNLOADS,
                    fileName
                )

                val downloadManager =
                    getSystemService(
                        Context.DOWNLOAD_SERVICE
                    ) as DownloadManager

                downloadManager.enqueue(request)

                Toast.makeText(
                    this@MainActivity,
                    "دانلود شروع شد",
                    Toast.LENGTH_SHORT
                ).show()

                android.util.Log.d(
                    "PilaneDownload",
                    "Download started: $url"
                )

            } catch (e: Exception) {

                android.util.Log.e(
                    "PilaneDownload",
                    "Download error",
                    e
                )

                Toast.makeText(
                    this@MainActivity,
                    "خطا در شروع دانلود: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    // ==========================================
    // پنجره گرافیکی تأیید خروج از اپلیکیشن
    // ==========================================

    private fun showExitConfirmation() {

        val dialog = Dialog(this)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dialog.setCancelable(true)

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(26), dp(24), dp(22))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    Color.rgb(39, 27, 78),
                    Color.rgb(54, 35, 105),
                    Color.rgb(34, 27, 68)
                )
            ).apply {
                cornerRadius = dp(26).toFloat()
                setStroke(dp(1), Color.argb(45, 255, 255, 255))
            }
        }

        val icon = TextView(this).apply {
            text = "🚪"
            textSize = 37f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(35, 255, 255, 255))
                setStroke(dp(1), Color.argb(75, 255, 255, 255))
            }
            layoutParams = LinearLayout.LayoutParams(dp(82), dp(82)).apply {
                bottomMargin = dp(18)
            }
        }

        val title = TextView(this).apply {
            text = "قصد خروج داری؟"
            textSize = 21f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }

        val message = TextView(this).apply {
            text = "می‌خواهی از اپلیکیشن پیلانه خارج شوی؟\nهر زمان بخواهی می‌توانی دوباره برگردی."
            textSize = 14f
            setTextColor(Color.rgb(222, 216, 241))
            gravity = Gravity.CENTER
            setLineSpacing(dp(5).toFloat(), 1f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(25) }
        }

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(52)
            )
        }

        val stayButton = Button(this).apply {
            text = "ادامه استفاده"
            textSize = 13f
            isAllCaps = false
            setTextColor(Color.rgb(48, 35, 83))
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(14).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(50), 1f).apply {
                marginEnd = dp(7)
            }
            setOnClickListener { dialog.dismiss() }
        }

        val exitConfirmButton = Button(this).apply {
            text = "بله، خارج شو"
            textSize = 13f
            isAllCaps = false
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(Color.rgb(218, 67, 91))
                cornerRadius = dp(14).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(50), 1f).apply {
                marginStart = dp(7)
            }
            setOnClickListener {
                dialog.dismiss()
                finishAffinity()
            }
        }

        buttons.addView(stayButton)
        buttons.addView(exitConfirmButton)

        val footer = TextView(this).apply {
            text = "P I L A N E"
            textSize = 10f
            setTextColor(Color.argb(125, 255, 255, 255))
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(19) }
        }

        container.addView(icon)
        container.addView(title)
        container.addView(message)
        container.addView(buttons)
        container.addView(footer)

        dialog.setContentView(container)
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setLayout(
                (resources.displayMetrics.widthPixels * 0.88f).toInt(),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            attributes = attributes.apply { dimAmount = 0.65f }
        }

        dialog.show()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.88f).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    // ==========================================
    // دکمه برگشت
    // ==========================================

    private fun setupBackButton() {

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {

                override fun handleOnBackPressed() {

                    if (
                        offlineLayout.visibility == View.VISIBLE
                    ) {
                        showExitConfirmation()
                        return
                    }

                    if (webView.canGoBack()) {
                        webView.goBack()
                    } else {
                        showExitConfirmation()
                    }
                }
            }
        )
    }

    // ==========================================
    // ذخیره وضعیت
    // ==========================================

    override fun onSaveInstanceState(outState: Bundle) {

        super.onSaveInstanceState(outState)

        webView.saveState(outState)
    }

    // ==========================================
    // آزادسازی منابع
    // ==========================================

    override fun onDestroy() {

        musicHandler.removeCallbacks(musicUpdateRunnable)

        mediaControllerFuture?.let {
            MediaController.releaseFuture(it)
        }

        mediaControllerFuture = null
        mediaController = null
        pendingTrack = null

        fileUploadCallback?.onReceiveValue(null)
        fileUploadCallback = null

        webView.stopLoading()
        webView.removeJavascriptInterface("PilaneMusic")
        webView.destroy()

        super.onDestroy()
    }
}
