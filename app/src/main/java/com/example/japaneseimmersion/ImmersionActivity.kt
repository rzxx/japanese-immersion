package com.example.japaneseimmersion

import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.roundToInt

abstract class ImmersionActivity : ComponentActivity() {
    protected lateinit var root: FrameLayout
    protected lateinit var page: LinearLayout
    protected lateinit var scroll: ScrollView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val paper = getColor(R.color.paper)
        if (Build.VERSION.SDK_INT >= 30) {
            @Suppress("DEPRECATION")
            window.setDecorFitsSystemWindows(false)
        } else {
            @Suppress("DEPRECATION")
            window.statusBarColor = paper
            @Suppress("DEPRECATION")
            window.navigationBarColor = paper
        }

        root = FrameLayout(this).apply { setBackgroundColor(paper) }
        if (Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener { view, insets ->
                val safe = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
                insets
            }
        }
        scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }
        page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val margin = resources.getDimensionPixelSize(R.dimen.reader_margin)
            setPadding(margin, dp(8), margin, dp(32))
        }
        scroll.addView(page, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        root.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            val width = (right - left - root.paddingLeft - root.paddingRight)
                .coerceAtMost(resources.getDimensionPixelSize(R.dimen.reader_max_width))
            if (width > 0 && (right - left != oldRight - oldLeft || scroll.layoutParams.width != width)) {
                scroll.layoutParams = scroll.layoutParams.apply { this.width = width }
            }
        }
        setContentView(root)
    }

    protected fun text(size: Float, color: Int = R.color.ink, locale: Locale = Locale.JAPANESE): TextView =
        TextView(this).apply {
            textSize = size
            textLocale = locale
            setTextColor(getColor(color))
        }

    protected fun action(label: Int, onClick: () -> Unit): TextView = action(getText(label), onClick)

    protected fun action(label: CharSequence, onClick: () -> Unit): TextView = text(14f, R.color.accent).apply {
        text = label
        minHeight = dp(48)
        minWidth = dp(48)
        gravity = Gravity.CENTER
        setPadding(dp(8), 0, dp(8), 0)
        val background = android.util.TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, background, true)
        setBackgroundResource(background.resourceId)
        isFocusable = true
        setOnClickListener { onClick() }
    }

    internal fun loadEdition(read: EditionStore.() -> Edition, display: (Edition) -> Unit) {
        thread(name = "daily-edition") {
            val result = runCatching { EditionStore(applicationContext).use { it.read() } }
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    result.onSuccess(display).onFailure {
                        android.util.Log.e("JapaneseImmersion", "Could not open edition", it)
                        Toast.makeText(this, R.string.reading_error, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    protected fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()
}
