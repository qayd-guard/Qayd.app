package com.qayd.android.service

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.qayd.android.R

/**
 * Instant, 100%-opaque, touch-swallowing TYPE_ACCESSIBILITY_OVERLAY block screen.
 * Fixes v1.0.0 delay & click-through issues:
 * - Synchronous display on main thread (ZERO Handler.post queue delay!).
 * - windowAnimations = 0 (ZERO fade-in lag — renders on the very next frame ~16ms!).
 * - Removes FLAG_NOT_FOCUSABLE & FLAG_NOT_TOUCHABLE while visible so taps/clicks
 *   CANNOT pass through to Uninstall / Force Stop / OK buttons behind it!
 * - Resizes to 0x0 + non-touchable when hidden.
 */
class QaydBlockOverlay(
    private val context: Context,
    private val onDismiss: (goHome: Boolean, redirectUrl: String?) -> Unit
) {
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var rootView: LinearLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var badgeView: TextView? = null
    private var quoteView: TextView? = null
    private var detailView: TextView? = null
    private var closeBtn: TextView? = null
    private var timer: CountDownTimer? = null

    @Volatile
    private var isVisible = false
    private var currentGoHome = false
    private var currentRedirectUrl: String? = null

    private fun runImmediateOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    fun attach() {
        runImmediateOnMain { attachInternal() }
    }

    private fun attachInternal() {
        if (rootView != null) return
        val density = context.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            isClickable = true
            isFocusable = true
            isFocusableInTouchMode = true
            setPadding(dp(28), dp(40), dp(28), dp(40))
            // 100% opaque midnight backdrop so nothing behind is visible or tappable
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    Color.parseColor("#FF060E1B"),
                    Color.parseColor("#FF0B1F2E"),
                    Color.parseColor("#FF05201D")
                )
            )
            visibility = View.GONE
        }

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(28), dp(32), dp(28), dp(28))
            background = GradientDrawable().apply {
                cornerRadius = dp(28).toFloat()
                setColor(Color.parseColor("#2AFFFFFF"))
                setStroke(dp(1), Color.parseColor("#55FFFFFF"))
            }
        }

        val logo = ImageView(context).apply {
            setImageResource(R.drawable.qayd_app_icon)
            layoutParams = LinearLayout.LayoutParams(dp(72), dp(72)).apply {
                bottomMargin = dp(18)
            }
        }

        val badge = TextView(context).apply {
            text = "تم الحظر بواسطة قَيد"
            setTextColor(Color.parseColor("#34D399"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(7), dp(16), dp(7))
            background = GradientDrawable().apply {
                cornerRadius = dp(999).toFloat()
                setColor(Color.parseColor("#3310B981"))
                setStroke(dp(1), Color.parseColor("#7734D399"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        badgeView = badge

        val quote = TextView(context).apply {
            text = "غضّ البصر راحة للقلب وصفاء للذهن — أنت أقوى من هذه اللحظة."
            setTextColor(Color.WHITE)
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setLineSpacing(dp(6).toFloat(), 1.15f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(20); bottomMargin = dp(12) }
        }
        quoteView = quote

        val detail = TextView(context).apply {
            text = ""
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 14f
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(24) }
        }
        detailView = detail

        val btn = TextView(context).apply {
            text = "إغلاق"
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(36), dp(12), dp(36), dp(12))
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor("#0EA5E9"), Color.parseColor("#10B981"))
            ).apply {
                cornerRadius = dp(999).toFloat()
            }
            isEnabled = false
            alpha = 0.65f
            setOnClickListener {
                hide()
                onDismiss(currentGoHome, currentRedirectUrl)
            }
        }
        closeBtn = btn

        card.addView(logo)
        card.addView(badge)
        card.addView(quote)
        card.addView(detail)
        card.addView(btn)

        root.addView(
            card,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        val lp = WindowManager.LayoutParams(
            0,
            0,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            HIDDEN_FLAGS,
            PixelFormat.OPAQUE
        ).apply {
            windowAnimations = 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                fitInsetsTypes = 0
            }
        }

        runCatching {
            wm.addView(root, lp)
            rootView = root
            layoutParams = lp
        }
    }

    fun show(
        category: String,
        reasonDetail: String,
        motivationalQuote: String,
        countdownSeconds: Int,
        goHomeOnDismiss: Boolean,
        redirectUrl: String?
    ) {
        runImmediateOnMain {
            if (rootView == null) attachInternal()
            val view = rootView ?: return@runImmediateOnMain
            val lp = layoutParams ?: return@runImmediateOnMain

            currentGoHome = goHomeOnDismiss
            currentRedirectUrl = redirectUrl?.takeIf { it.startsWith("https://") || it.startsWith("http://") }

            badgeView?.text = "حظر قَيد • $category"
            quoteView?.text = motivationalQuote.ifBlank {
                "غضّ البصر راحة للقلب وصفاء للذهن — أنت أقوى من هذه اللحظة."
            }
            detailView?.text = reasonDetail.take(180)

            val sec = countdownSeconds.coerceIn(0, 10)
            timer?.cancel()
            if (sec <= 0) {
                closeBtn?.text = "إغلاق"
                closeBtn?.isEnabled = true
                closeBtn?.alpha = 1f
            } else {
                closeBtn?.isEnabled = false
                closeBtn?.alpha = 0.65f
                closeBtn?.text = "انتظر ($sec)"
                timer = object : CountDownTimer(sec * 1000L, 1000L) {
                    override fun onTick(ms: Long) {
                        val rem = ((ms + 900L) / 1000L).toInt().coerceAtLeast(1)
                        closeBtn?.text = "انتظر ($rem)"
                    }

                    override fun onFinish() {
                        closeBtn?.text = "إغلاق"
                        closeBtn?.isEnabled = true
                        closeBtn?.alpha = 1f
                    }
                }.start()
            }

            if (!isVisible) {
                isVisible = true
                lp.width = WindowManager.LayoutParams.MATCH_PARENT
                lp.height = WindowManager.LayoutParams.MATCH_PARENT
                lp.flags = VISIBLE_FLAGS
                lp.windowAnimations = 0
                view.visibility = View.VISIBLE
                runCatching { wm.updateViewLayout(view, lp) }
                view.requestFocus()
                view.invalidate()
            }
        }
    }

    fun hide() {
        runImmediateOnMain {
            timer?.cancel()
            timer = null
            isVisible = false
            val view = rootView ?: return@runImmediateOnMain
            val lp = layoutParams ?: return@runImmediateOnMain
            view.visibility = View.GONE
            lp.width = 0
            lp.height = 0
            lp.flags = HIDDEN_FLAGS
            runCatching { wm.updateViewLayout(view, lp) }
        }
    }

    fun isShowing(): Boolean = isVisible

    fun detach() {
        runImmediateOnMain {
            timer?.cancel()
            timer = null
            isVisible = false
            rootView?.let { v ->
                runCatching { wm.removeViewImmediate(v) }
            }
            rootView = null
            layoutParams = null
        }
    }

    companion object {
        private const val HIDDEN_FLAGS =
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN

        private val VISIBLE_FLAGS: Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_FULLSCREEN
        }
    }
}
