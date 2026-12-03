
package ir.pilane.app

import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var progressBar: ProgressBar
    private lateinit var rootLayout: FrameLayout

    private lateinit var offlineLayout: LinearLayout
    private lateinit var offlineMessage: TextView
    private lateinit var exitButton: Button

    private var fileUploadCallback:
        android.webkit.ValueCallback<Array<Uri>>? = null

    private val websiteUrl = BuildConfig.SITE_URL

    private var currentUrl = websiteUrl

    private val filePickerRequest = 1001

    private var pageLoadFailed = false

    private val primaryColor: Int
        get() = parseColor(BuildConfig.PRIMARY_COLOR, Color.rgb(103, 80, 164))

    private val statusBarColor: Int
        get() = parseColor(BuildConfig.STATUS_BAR_COLOR, primaryColor)

    private val navigationBarColor: Int
        get() = parseColor(BuildConfig.NAVIGATION_BAR_COLOR, Color.BLACK)

    private val loadingBackgroundColor: Int
        get() = parseColor(BuildConfig.LOADING_BACKGROUND_COLOR, Color.WHITE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        applySystemSettings()

        rootLayout = FrameLayout(this).apply {
            setBackgroundColor(loadingBackgroundColor)
        }

        webView = WebView(this)

        progressBar = ProgressBar(
            this,
            null,
            android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 100
            progress = 0
            progressTintList =
                android.content.res.ColorStateList.valueOf(primaryColor)
        }

        rootLayout.addView(
            webView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        val progressParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(5)
        )

        rootLayout.addView(progressBar, progressParams)

        createOfflinePage()

        setContentView(rootLayout)

        if (!BuildConfig.WEBVIEW_ENABLED) {
            showOfflinePage(
                "نمایش سایت در این اپلیکیشن غیرفعال شده است."
            )
        } else {
            configureWebView()

            if (savedInstanceState == null) {
                webView.loadUrl(websiteUrl)
            } else {
                val restored = webView.restoreState(savedInstanceState)

                if (restored == null) {
                    webView.loadUrl(websiteUrl)
                }

                currentUrl = webView.url ?: websiteUrl
            }
        }

        setupBackButton()
    }

    // ==========================================
    // تنظیمات سیستم اندروید
    // ==========================================

    private fun applySystemSettings() {

        window.statusBarColor = statusBarColor
        window.navigationBarColor = navigationBarColor

        window.decorView.systemUiVisibility =
            if (isLightColor(statusBarColor)) {
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            } else {
                0
            }

        if (BuildConfig.FULLSCREEN) {
            window.setFlags(
                WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN
            )
        }

        if (BuildConfig.KEEP_SCREEN_ON) {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }

        requestedOrientation = when (
            BuildConfig.APP_ORIENTATION.lowercase()
        ) {
            "portrait" -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            "landscape" -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    private fun isLightColor(color: Int): Boolean {

        val red = Color.red(color)
        val green = Color.green(color)
        val blue = Color.blue(color)

        val brightness =
            (red * 299 + green * 587 + blue * 114) / 1000

        return brightness >= 150
    }

    private fun parseColor(value: String, fallback: Int): Int {
        return try {
            Color.parseColor(value)
        } catch (e: Exception) {
            fallback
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
            text = BuildConfig.OFFLINE_MESSAGE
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
                finishAffinity()
            }
        }

        val footer = TextView(this).apply {
            text = "APP"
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

    private fun showOfflinePage(message: String? = null) {

        runOnUiThread {

            if (pageLoadFailed) return@runOnUiThread

            pageLoadFailed = true

            webView.stopLoading()
            webView.visibility = View.GONE

            progressBar.visibility = View.GONE

            offlineMessage.text =
                message ?: BuildConfig.OFFLINE_MESSAGE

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

        settings.javaScriptEnabled =
            BuildConfig.JAVASCRIPT_ENABLED

        settings.domStorageEnabled =
            BuildConfig.DOM_STORAGE_ENABLED

        settings.databaseEnabled =
            BuildConfig.DATABASE_STORAGE_ENABLED

        settings.mediaPlaybackRequiresUserGesture =
            !BuildConfig.MEDIA_AUTOPLAY

        settings.loadsImagesAutomatically = true

        settings.javaScriptCanOpenWindowsAutomatically = true

        settings.setSupportMultipleWindows(false)

        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true

        settings.allowFileAccess = false

        settings.allowContentAccess =
            BuildConfig.FILE_UPLOAD_ENABLED

        settings.builtInZoomControls =
            BuildConfig.ZOOM_ENABLED

        settings.displayZoomControls = false

        // اصلاح خطای کامپایل setSupportZoom
        settings.setSupportZoom(BuildConfig.ZOOM_ENABLED)

        settings.textZoom = BuildConfig.TEXT_ZOOM.coerceIn(50, 200)

        settings.cacheMode = when (
            BuildConfig.CACHE_MODE.lowercase()
        ) {
            "no_cache" -> WebSettings.LOAD_NO_CACHE
            "cache_only" -> WebSettings.LOAD_CACHE_ONLY
            "cache_else_network" -> WebSettings.LOAD_CACHE_ELSE_NETWORK
            else -> WebSettings.LOAD_DEFAULT
        }

        settings.mixedContentMode = when (
            BuildConfig.MIXED_CONTENT_MODE.lowercase()
        ) {
            "always" ->
                WebSettings.MIXED_CONTENT_ALWAYS_ALLOW

            "compatibility" ->
                WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE

            else ->
                WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }

        if (BuildConfig.CLEAR_CACHE) {
            webView.clearCache(true)
            webView.clearHistory()
        }

        if (BuildConfig.CUSTOM_USER_AGENT.isNotBlank()) {
            settings.userAgentString =
                BuildConfig.CUSTOM_USER_AGENT
        }

        CookieManager.getInstance().apply {
            setAcceptCookie(BuildConfig.COOKIE_ENABLED)

            setAcceptThirdPartyCookies(
                webView,
                BuildConfig.THIRD_PARTY_COOKIES_ENABLED
            )
        }

        webView.setBackgroundColor(loadingBackgroundColor)

        webView.webViewClient = object : WebViewClient() {

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {

                return handleUrl(request.url)
            }

            override fun onPageStarted(
                view: WebView,
                url: String?,
                favicon: android.graphics.Bitmap?
            ) {

                pageLoadFailed = false

                if (!url.isNullOrBlank()) {
                    currentUrl = url
                }

                progressBar.visibility = View.VISIBLE
                progressBar.progress = 0

                offlineLayout.visibility = View.GONE
                webView.visibility = View.VISIBLE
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
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError
            ) {

                if (
                    request.isForMainFrame &&
                    BuildConfig.OFFLINE_ENABLED
                ) {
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
                    errorResponse.statusCode >= 500 &&
                    BuildConfig.OFFLINE_ENABLED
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

                if (!BuildConfig.FILE_UPLOAD_ENABLED) {
                    callback.onReceiveValue(null)
                    return false
                }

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

                    fileUploadCallback?.onReceiveValue(null)
                    fileUploadCallback = null

                    false
                }
            }
        }

        setupDownloadListener()
    }

    // ==========================================
    // مدیریت لینک‌ها
    // ==========================================

    private fun handleUrl(uri: Uri): Boolean {

        val scheme = uri.scheme?.lowercase() ?: ""

        if (
            scheme == "tel" ||
            scheme == "sms" ||
            scheme == "mailto"
        ) {

            if (!BuildConfig.TEL_SMS_MAILTO_ENABLED) {
                return true
            }

            openExternalUrl(uri)
            return true
        }

        if (scheme != "http" && scheme != "https") {
            openExternalUrl(uri)
            return true
        }

        val isInternal = isInternalUrl(uri)

        if (isInternal) {
            return false
        }

        return when (
            BuildConfig.EXTERNAL_LINKS_MODE.lowercase()
        ) {
            "inside" -> false

            "ask" -> {
                showExternalLinkDialog(uri)
                true
            }

            else -> {
                openExternalUrl(uri)
                true
            }
        }
    }

    private fun isInternalUrl(uri: Uri): Boolean {

        val baseHost = try {
            Uri.parse(websiteUrl).host?.lowercase() ?: ""
        } catch (e: Exception) {
            ""
        }

        val host = uri.host?.lowercase() ?: ""

        if (baseHost.isBlank() || host.isBlank()) {
            return false
        }

        return host == baseHost ||
            host.endsWith(".$baseHost")
    }

    private fun showExternalLinkDialog(uri: Uri) {

        AlertDialog.Builder(this)
            .setTitle("باز کردن لینک")
            .setMessage("آیا می‌خواهید این لینک را در مرورگر باز کنید؟")
            .setPositiveButton("باز کردن") { _, _ ->
                openExternalUrl(uri)
            }
            .setNegativeButton("لغو", null)
            .show()
    }

    private fun openExternalUrl(uri: Uri) {

        try {

            startActivity(
                Intent(Intent.ACTION_VIEW, uri)
            )

        } catch (e: Exception) {

            Toast.makeText(
                this,
                "امکان باز کردن این لینک وجود ندارد",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    // ==========================================
    // مدیریت دانلود فایل‌ها
    // ==========================================

    private fun setupDownloadListener() {

        webView.setDownloadListener(
            object : DownloadListener {

                override fun onDownloadStart(
                    url: String,
                    userAgent: String,
                    contentDisposition: String,
                    mimeType: String,
                    contentLength: Long
                ) {

                    if (!BuildConfig.FILE_DOWNLOAD_ENABLED) {
                        Toast.makeText(
                            this@MainActivity,
                            "دانلود فایل غیرفعال است",
                            Toast.LENGTH_SHORT
                        ).show()

                        return
                    }

                    try {

                        val request =
                            DownloadManager.Request(Uri.parse(url))

                        request.setMimeType(mimeType)

                        val cookies =
                            CookieManager.getInstance()
                                .getCookie(url)

                        if (!cookies.isNullOrBlank()) {
                            request.addRequestHeader(
                                "Cookie",
                                cookies
                            )
                        }

                        request.addRequestHeader(
                            "User-Agent",
                            userAgent
                        )

                        request.setTitle(
                            URLUtil.guessFileName(
                                url,
                                contentDisposition,
                                mimeType
                            )
                        )

                        request.setDescription("در حال دانلود فایل")

                        request.setNotificationVisibility(
                            DownloadManager.Request
                                .VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                        )

                        request.setDestinationInExternalPublicDir(
                            Environment.DIRECTORY_DOWNLOADS,
                            URLUtil.guessFileName(
                                url,
                                contentDisposition,
                                mimeType
                            )
                        )

                        val manager =
                            getSystemService(
                                Context.DOWNLOAD_SERVICE
                            ) as DownloadManager

                        manager.enqueue(request)

                        Toast.makeText(
                            this@MainActivity,
                            "دانلود شروع شد",
                            Toast.LENGTH_SHORT
                        ).show()

                    } catch (e: Exception) {

                        Toast.makeText(
                            this@MainActivity,
                            "خطا در شروع دانلود",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        )
    }

    // ==========================================
    // انتخاب و آپلود فایل
    // ==========================================

    @Deprecated("Deprecated in Android API")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {

        super.onActivityResult(
            requestCode,
            resultCode,
            data
        )

        if (requestCode == filePickerRequest) {

            val results =
                if (
                    resultCode == Activity.RESULT_OK &&
                    data != null
                ) {

                    val clipData = data.clipData

                    if (clipData != null) {

                        Array(clipData.itemCount) {
                            clipData.getItemAt(it).uri
                        }

                    } else {

                        data.data?.let {
                            arrayOf(it)
                        }
                    }

                } else {
                    null
                }

            fileUploadCallback?.onReceiveValue(results)
            fileUploadCallback = null
        }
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
                        finishAffinity()
                        return
                    }

                    if (webView.canGoBack()) {
                        webView.goBack()
                    } else {
                        finish()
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

        if (::webView.isInitialized) {
            webView.saveState(outState)
        }
    }

    // ==========================================
    // آزادسازی منابع
    // ==========================================

    override fun onDestroy() {

        if (::webView.isInitialized) {

            fileUploadCallback?.onReceiveValue(null)
            fileUploadCallback = null

            webView.stopLoading()
            webView.destroy()
        }

        super.onDestroy()
    }
}
