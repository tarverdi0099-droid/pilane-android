
package ir.pilane.app

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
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
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var progressBar: ProgressBar
    private lateinit var rootLayout: FrameLayout

    private lateinit var offlineLayout: LinearLayout
    private lateinit var offlineMessage: TextView
    private lateinit var retryButton: Button

    private var fileUploadCallback:
        android.webkit.ValueCallback<Array<Uri>>? = null

    private val websiteUrl = "https://pilane.ir"
    private var currentUrl = websiteUrl

    private val filePickerRequest = 1001

    // وضعیت خطای بارگذاری صفحه اصلی
    private var pageLoadFailed = false

    // جلوگیری از چند بار تلاش همزمان
    private var isRetrying = false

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
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(5)
        )

        rootLayout.addView(progressBar, progressParams)

        createOfflinePage()

        setContentView(rootLayout)

        configureWebView()

        if (savedInstanceState == null) {
            webView.loadUrl(websiteUrl)
        } else {
            webView.restoreState(savedInstanceState)
            currentUrl = webView.url ?: websiteUrl
        }

        setupBackButton()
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
                "برای استفاده از پیلانه، اتصال اینترنت خود را بررسی کنید و دوباره تلاش کنید."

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

        retryButton = Button(this).apply {
            text = "تلاش مجدد"
            textSize = 16f
            isAllCaps = false
            setTextColor(Color.WHITE)

            background = GradientDrawable().apply {
                setColor(Color.rgb(133, 83, 220))
                cornerRadius = dp(16).toFloat()
            }

            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(55)
            )

            setOnClickListener {
                retryLoading()
            }
        }

        val footer = TextView(this).apply {
            text = "PILANE"
            textSize = 13f
            setTextColor(Color.argb(130, 255, 255, 255))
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
        offlineLayout.addView(retryButton)
        offlineLayout.addView(footer)

        offlineLayout.visibility = View.GONE

        // صفحه خطا بالاتر از WebView قرار می‌گیرد
        rootLayout.addView(
            offlineLayout,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }

    // ==========================================
    // بررسی اینترنت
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
    // نمایش صفحه خطا
    // ==========================================

    private fun showOfflinePage() {

        runOnUiThread {

            pageLoadFailed = true
            isRetrying = false

            progressBar.visibility = View.GONE

            offlineLayout.visibility = View.VISIBLE

            retryButton.isEnabled = true
            retryButton.text = "تلاش مجدد"

            offlineMessage.text =
                "اتصال به سایت برقرار نشد. اینترنت خود را بررسی کنید و دوباره تلاش کنید."

            offlineLayout.bringToFront()
        }
    }

    // ==========================================
    // تلاش مجدد برای اتصال
    // ==========================================

    private fun retryLoading() {

        if (isRetrying) return

        if (!isInternetAvailable()) {

            offlineMessage.text =
                "هنوز اتصال اینترنت برقرار نشده است. لطفاً اینترنت خود را بررسی کنید."

            Toast.makeText(
                this,
                "اتصال اینترنت برقرار نیست",
                Toast.LENGTH_SHORT
            ).show()

            return
        }

        isRetrying = true
        pageLoadFailed = false

        // صفحه اختصاصی همچنان نمایش داده می‌شود
        offlineLayout.visibility = View.VISIBLE
        offlineLayout.bringToFront()

        offlineMessage.text =
            "در حال اتصال به پیلانه..."

        retryButton.isEnabled = false
        retryButton.text = "در حال اتصال..."

        progressBar.visibility = View.VISIBLE
        progressBar.progress = 0

        webView.stopLoading()

        // بارگذاری دوباره آدرس اصلی یا آخرین صفحه
        webView.loadUrl(
            currentUrl.ifBlank { websiteUrl }
        )
    }

    // ==========================================
    // تنظیمات WebView
    // ==========================================

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView() {

        val settings = webView.settings

        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true

        // اجازه پخش خودکار ویدئو با صدا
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

                progressBar.visibility = View.GONE

                // فقط اگر خطایی رخ نداده باشد،
                // صفحه اختصاصی را مخفی می‌کنیم.

                if (!pageLoadFailed) {

                    offlineLayout.visibility = View.GONE

                    isRetrying = false

                    retryButton.isEnabled = true
                    retryButton.text = "تلاش مجدد"
                }
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError
            ) {

                // فقط خطای صفحه اصلی مهم است.
                // خطای تصاویر و فایل‌های جانبی نباید
                // کل صفحه را به حالت آفلاین ببرد.

                if (request.isForMainFrame) {
                    showOfflinePage()
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {

            override fun onProgressChanged(
                view: WebView,
                newProgress: Int
            ) {

                progressBar.progress = newProgress

                if (
                    newProgress >= 100 &&
                    !pageLoadFailed
                ) {
                    progressBar.visibility = View.GONE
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

                        if (webView.canGoBack()) {
                            offlineLayout.visibility = View.GONE
                            webView.goBack()
                        } else {
                            finish()
                        }

                    } else if (webView.canGoBack()) {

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

        webView.saveState(outState)
    }

    // ==========================================
    // آزادسازی منابع
    // ==========================================

    override fun onDestroy() {

        fileUploadCallback?.onReceiveValue(null)
        fileUploadCallback = null

        webView.stopLoading()
        webView.destroy()

        super.onDestroy()
    }
}
