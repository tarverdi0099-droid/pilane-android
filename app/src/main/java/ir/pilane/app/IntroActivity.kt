package ir.pilane.app

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2

class IntroActivity : AppCompatActivity() {

    private lateinit var viewPager: ViewPager2
    private lateinit var dotsContainer: LinearLayout
    private lateinit var nextButton: Button
    private lateinit var skipButton: TextView

    private val pages = listOf(
        IntroPage(
            emoji = "🎧",
            title = "به پیلانه خوش آمدید",
            description = "دنیای صداهای بی‌نظیر و پادکست‌های اختصاصی، همه در یک اپلیکیشن."
        ),
        IntroPage(
            emoji = "🔔",
            title = "از هیچ چیز جا نمانید",
            description = "با اعلان‌های هوشمند، از جدیدترین محتواها بلافاصله باخبر شوید."
        ),
        IntroPage(
            emoji = "🚀",
            title = "آماده شروع هستید؟",
            description = "همین حالا وارد پیلانه شوید و تجربه‌ای متفاوت از شنیدن داشته باشید."
        )
    )

    private data class IntroPage(
        val emoji: String,
        val title: String,
        val description: String
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.WHITE
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
        }

        // ===== ViewPager2 داخل FrameLayout با weight =====
        viewPager = ViewPager2(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        viewPager.adapter = IntroAdapter(pages)

        viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                updateDots(position)
                updateButtons(position)
            }
        })

        val pagerContainer = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        pagerContainer.addView(viewPager)

        root.addView(pagerContainer)

        // ===== Dots =====
        dotsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(20), 0, dp(20))
        }

        root.addView(
            dotsContainer,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        // ===== Buttons row =====
        val buttonRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(8), dp(24), dp(32))
        }

        skipButton = TextView(this).apply {
            text = "رد کردن"
            textSize = 15f
            setTextColor(Color.rgb(120, 120, 120))
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(14), dp(16), dp(14))

            layoutParams = LinearLayout.LayoutParams(0, dp(52), 1f)

            setOnClickListener { finishIntro() }
        }

        nextButton = Button(this).apply {
            text = "بعدی"
            textSize = 15f
            isAllCaps = false
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)

            background = GradientDrawable().apply {
                setColor(Color.rgb(48, 29, 91))
                cornerRadius = dp(16).toFloat()
            }

            layoutParams = LinearLayout.LayoutParams(0, dp(52), 2f)

            setOnClickListener {
                if (viewPager.currentItem < pages.size - 1) {
                    viewPager.currentItem = viewPager.currentItem + 1
                } else {
                    finishIntro()
                }
            }
        }

        buttonRow.addView(skipButton)
        buttonRow.addView(nextButton)

        root.addView(buttonRow)

        setContentView(root)

        buildDots()
        updateDots(0)
        updateButtons(0)
    }

    private fun buildDots() {
        dotsContainer.removeAllViews()

        for (i in pages.indices) {
            val dot = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.rgb(220, 220, 230))
                }

                layoutParams = LinearLayout.LayoutParams(dp(8), dp(8)).apply {
                    marginStart = dp(4)
                    marginEnd = dp(4)
                }
            }
            dotsContainer.addView(dot)
        }
    }

    private fun updateDots(selectedIndex: Int) {
        for (i in 0 until dotsContainer.childCount) {
            val dot = dotsContainer.getChildAt(i)

            dot.layoutParams = (dot.layoutParams as LinearLayout.LayoutParams).apply {
                width = if (i == selectedIndex) dp(22) else dp(8)
                height = dp(8)
            }

            (dot.background as? GradientDrawable)?.setColor(
                if (i == selectedIndex) Color.rgb(48, 29, 91)
                else Color.rgb(220, 220, 230)
            )

            dot.requestLayout()
        }
    }

    private fun updateButtons(position: Int) {
        if (position == pages.size - 1) {
            nextButton.text = "شروع کنیم"
            skipButton.visibility = View.INVISIBLE
        } else {
            nextButton.text = "بعدی"
            skipButton.visibility = View.VISIBLE
        }
    }

    private fun finishIntro() {
        getSharedPreferences("pilane_prefs", MODE_PRIVATE)
            .edit()
            .putBoolean("intro_seen", true)
            .apply()

        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    // ===== Adapter =====
    private inner class IntroAdapter(
        private val items: List<IntroPage>
    ) : RecyclerView.Adapter<IntroAdapter.PageHolder>() {

        inner class PageHolder(
            val container: LinearLayout,
            val emoji: TextView,
            val title: TextView,
            val description: TextView
        ) : RecyclerView.ViewHolder(container)

        override fun onCreateViewHolder(
            parent: ViewGroup,
            viewType: Int
        ): PageHolder {

            val emojiView = TextView(parent.context).apply {
                textSize = 80f
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(32) }
            }

            val titleView = TextView(parent.context).apply {
                textSize = 24f
                setTextColor(Color.rgb(30, 20, 60))
                gravity = Gravity.CENTER
                typeface = Typeface.DEFAULT_BOLD
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(16) }
            }

            val descView = TextView(parent.context).apply {
                textSize = 15f
                setTextColor(Color.rgb(110, 110, 130))
                gravity = Gravity.CENTER
                setLineSpacing(dp(6).toFloat(), 1f)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }

            val container = LinearLayout(parent.context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(32), dp(40), dp(32), dp(20))
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                addView(emojiView)
                addView(titleView)
                addView(descView)
            }

            return PageHolder(container, emojiView, titleView, descView)
        }

        override fun onBindViewHolder(holder: PageHolder, position: Int) {
            val item = items[position]
            holder.emoji.text = item.emoji
            holder.title.text = item.title
            holder.description.text = item.description
        }

        override fun getItemCount(): Int = items.size
    }
}
