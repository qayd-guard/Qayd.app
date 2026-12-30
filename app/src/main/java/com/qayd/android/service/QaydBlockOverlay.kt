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
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.qayd.android.R

/**
 * Instant, 100%-opaque, touch-swallowing TYPE_ACCESSIBILITY_OVERLAY block screen.
 * - Synchronous display on frame 0 with windowAnimations = 0 (zero lag on anti-uninstall!).
 * - Subtle Apple-like spring animation ONLY on the inner card content while the opaque
 *   backdrop already swallows all touches beneath it.
 * - Calls onDismiss AFTER hiding the overlay and releasing window focus so browser BACK
 *   navigation reaches the underlying app reliably instead of being swallowed.
 */
class QaydBlockOverlay(
    private val context: Context,
    private val onDismiss: () -> Unit
) {
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var rootView: LinearLayout? = null
    private var cardView: LinearLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var badgeView: TextView? = null
    private var quoteView: TextView? = null
    private var detailView: TextView? = null
    private var closeBtn: TextView? = null
    private var timer: CountDownTimer? = null
    private var currentButtonLabel: String = "العودة"

    @Volatile
    private var isVisible = false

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
            alpha = 1f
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
                cornerRadius = dp(30).toFloat()
                setColor(Color.parseColor("#2AFFFFFF"))
                setStroke(dp(1), Color.parseColor("#55FFFFFF"))
            }
        }
        cardView = card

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
            text = currentButtonLabel
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(40), dp(13), dp(40), dp(13))
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor("#0EA5E9"), Color.parseColor("#10B981"))
            ).apply {
                cornerRadius = dp(999).toFloat()
            }
            isEnabled = false
            alpha = 0.65f
            setOnClickListener {
                // Capture callback & hide synchronously FIRST so underlying window regains focus
                hide()
                onDismiss()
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
        buttonLabel: String = "العودة"
    ) {
        runImmediateOnMain {
            if (rootView == null) attachInternal()
            val view = rootView ?: return@runImmediateOnMain
            val lp = layoutParams ?: return@runImmediateOnMain

            currentButtonLabel = buttonLabel.ifBlank { "العودة" }
            badgeView?.text = "حظر قَيد • $category"
            quoteView?.text = motivationalQuote.ifBlank {
                "غضّ البصر راحة للقلب وصفاء للذهن — أنت أقوى من هذه اللحظة."
            }
            detailView?.text = reasonDetail.take(180)

            val sec = countdownSeconds.coerceIn(0, 10)
            timer?.cancel()
            if (sec <= 0) {
                closeBtn?.text = currentButtonLabel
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
                        closeBtn?.text = currentButtonLabel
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

                // Inner card pops smoothly with Apple-like overshoot while opaque backdrop already blocks taps!
                cardView?.let { c ->
                    c.animate().cancel()
                    c.scaleX = 0.92f
                    c.scaleY = 0.92f
                    c.translationY = 24f
                    c.alpha = 0.92f
                    c.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .translationY(0f)
                        .alpha(1f)
                        .setDuration(260L)
                        .setInterpolator(OvershootInterpolator(1.05f))
                        .start()
                }
            }
        }
    }

    fun hide() {
        runImmediateOnMain {
            timer?.cancel()
            timer = null
            cardView?.animate()?.cancel()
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
            cardView?.animate()?.cancel()
            isVisible = false
            rootView?.let { v ->
                runCatching { wm.removeViewImmediate(v) }
            }
            rootView = null
            cardView = null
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
