package com.oncab.driver.Classes

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import com.oncab.driver.R

class SwipeButton @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : ConstraintLayout(context, attrs, defStyleAttr) {

    private var slidingButton: ImageView? = null
    private var progressBar: ProgressBar? = null
    private var initialX: Float = 0f
    private var initialTouchX: Float = 0f
    private var active: Boolean = false
    private var isLoading: Boolean = false
    private var centerText: TextView? = null
    private var leftIconContainer: LinearLayout? = null
    private var currentAnimator: ValueAnimator? = null

    private var onStateChangeListener: OnStateChangeListener? = null

    interface OnStateChangeListener {
        fun onStateChange(active: Boolean)
    }

    init {
        init(context)
    }

    private fun dpToPx(dp: Float): Float {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, resources.displayMetrics)
    }

    private fun init(context: Context) {
        updateBackgroundDrawable()

        // 1. Left Icon Container: Chevron '>>' + Vertical Line '|'
        leftIconContainer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL

            val chevron = ImageView(context).apply {
                setImageDrawable(ContextCompat.getDrawable(context, R.drawable.ic_swipe_double_chevron))
                val cParams = LinearLayout.LayoutParams(dpToPx(20f).toInt(), dpToPx(20f).toInt())
                layoutParams = cParams
            }
            addView(chevron)

            val divider = View(context).apply {
                setBackgroundColor(Color.parseColor("#B3FFFFFF")) // Semi-transparent white line
                val dParams = LinearLayout.LayoutParams(dpToPx(1.5f).toInt(), dpToPx(18f).toInt()).apply {
                    setMargins(dpToPx(8f).toInt(), 0, dpToPx(8f).toInt(), 0)
                }
                layoutParams = dParams
            }
            addView(divider)

            val params = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                startToStart = LayoutParams.PARENT_ID
                topToTop = LayoutParams.PARENT_ID
                bottomToBottom = LayoutParams.PARENT_ID
                marginStart = dpToPx(14f).toInt()
            }
            layoutParams = params
        }
        addView(leftIconContainer)

        // 2. Center Text Label
        centerText = TextView(context).apply {
            gravity = Gravity.CENTER
            text = "SWIPE TO GO ONLINE"
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.04f

            val params = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                startToStart = LayoutParams.PARENT_ID
                endToEnd = LayoutParams.PARENT_ID
                topToTop = LayoutParams.PARENT_ID
                bottomToBottom = LayoutParams.PARENT_ID
            }
            layoutParams = params
        }
        addView(centerText)

        // 3. Sliding White Circle Thumb Button
        slidingButton = ImageView(context).apply {
            val buttonBg = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
            }
            background = buttonBg
            setImageDrawable(ContextCompat.getDrawable(context, R.drawable.ic_swipe_arrow_red))
            val paddingPx = dpToPx(12f).toInt()
            setPadding(paddingPx, paddingPx, paddingPx, paddingPx)

            val btnSize = dpToPx(48f).toInt()
            val params = LayoutParams(btnSize, btnSize).apply {
                topToTop = LayoutParams.PARENT_ID
                bottomToBottom = LayoutParams.PARENT_ID
                startToStart = LayoutParams.PARENT_ID
                setMargins(dpToPx(4f).toInt(), dpToPx(4f).toInt(), dpToPx(4f).toInt(), dpToPx(4f).toInt())
            }
            layoutParams = params

            setOnTouchListener(getButtonTouchListener())
        }
        addView(slidingButton)

        // 4. Loading Spinner (Hidden by default)
        progressBar = ProgressBar(context, null, android.R.attr.progressBarStyleSmall).apply {
            visibility = View.GONE
            indeterminateDrawable?.setTint(Color.WHITE)
            val pSize = dpToPx(24f).toInt()
            val params = LayoutParams(pSize, pSize).apply {
                endToEnd = LayoutParams.PARENT_ID
                topToTop = LayoutParams.PARENT_ID
                bottomToBottom = LayoutParams.PARENT_ID
                marginEnd = dpToPx(16f).toInt()
            }
            layoutParams = params
        }
        addView(progressBar)
    }

    private fun updateBackgroundDrawable() {
        val backgroundDrawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 1000f
            // Red when Offline (#DC2626), Green when Online (#16A34A)
            val fillColor = if (active) Color.parseColor("#16A34A") else Color.parseColor("#DC2626")
            setColor(fillColor)
            setStroke(dpToPx(2.5f).toInt(), Color.WHITE) // Outer White Border
        }
        background = backgroundDrawable
    }

    fun setOnStateChangeListener(listener: OnStateChangeListener) {
        this.onStateChangeListener = listener
    }

    fun setLoading(loading: Boolean) {
        this.isLoading = loading
        progressBar?.visibility = if (loading) View.VISIBLE else View.GONE
    }

    fun setState(active: Boolean, triggerListener: Boolean = true, animate: Boolean = false) {
        this.active = active
        setLoading(false)
        if (width == 0) {
            post {
                if (active) {
                    expandButton(triggerListener, animate)
                } else {
                    collapseButton(triggerListener, animate)
                }
            }
        } else {
            if (active) {
                expandButton(triggerListener, animate)
            } else {
                collapseButton(triggerListener, animate)
            }
        }
    }

    private fun getButtonTouchListener(): OnTouchListener {
        return OnTouchListener { v, event ->
            if (slidingButton == null || isLoading) return@OnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    currentAnimator?.cancel()
                    initialTouchX = event.rawX
                    initialX = slidingButton!!.x
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val deltaX = event.rawX - initialTouchX
                    var newX = initialX + deltaX

                    val marginPx = dpToPx(4f)
                    val buttonW = if (slidingButton!!.width > 0) slidingButton!!.width else dpToPx(48f).toInt()
                    val maxScroll = (width - buttonW - marginPx).coerceAtLeast(marginPx)
                    if (newX < marginPx) newX = marginPx
                    if (newX > maxScroll) newX = maxScroll

                    slidingButton!!.x = newX

                    val progress = if (maxScroll > marginPx) (newX - marginPx) / (maxScroll - marginPx) else 0f
                    if (active) {
                        centerText?.alpha = progress.coerceIn(0.3f, 1f)
                    } else {
                        centerText?.alpha = (1f - progress).coerceIn(0.3f, 1f)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val marginPx = dpToPx(4f)
                    val buttonW = if (slidingButton!!.width > 0) slidingButton!!.width else dpToPx(48f).toInt()
                    val maxScroll = (width - buttonW - marginPx).coerceAtLeast(marginPx)
                    if (active) {
                        // Swiping left when Online goes Offline
                        if (slidingButton!!.x < maxScroll * 0.6f) {
                            collapseButton(true, true)
                        } else {
                            expandButton(false, true)
                        }
                    } else {
                        // Swiping right when Offline goes Online
                        if (slidingButton!!.x > maxScroll * 0.4f) {
                            expandButton(true, true)
                        } else {
                            collapseButton(false, true)
                        }
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun expandButton(triggerListener: Boolean, animate: Boolean = true) {
        if (width == 0 || slidingButton == null || slidingButton!!.width == 0) {
            post { expandButton(triggerListener, animate) }
            return
        }
        active = true
        updateBackgroundDrawable()
        centerText?.text = "SWIPE TO GO OFFLINE"
        centerText?.alpha = 1f
        slidingButton?.setImageDrawable(ContextCompat.getDrawable(context, R.drawable.ic_swipe_arrow_green))

        val marginPx = dpToPx(4f)
        val buttonW = slidingButton!!.width
        val maxScroll = (width - buttonW - marginPx).coerceAtLeast(marginPx)

        currentAnimator?.cancel()
        if (animate) {
            val animator = ObjectAnimator.ofFloat(slidingButton, "x", slidingButton!!.x, maxScroll)
            animator.duration = 200
            animator.interpolator = AccelerateDecelerateInterpolator()
            animator.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (triggerListener) {
                        val feedbackConstant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            android.view.HapticFeedbackConstants.CONFIRM
                        } else {
                            android.view.HapticFeedbackConstants.LONG_PRESS
                        }
                        performHapticFeedback(feedbackConstant)
                        onStateChangeListener?.onStateChange(active)
                    }
                }
            })
            currentAnimator = animator
            animator.start()
        } else {
            slidingButton?.x = maxScroll
            if (triggerListener) {
                onStateChangeListener?.onStateChange(active)
            }
        }
    }

    private fun collapseButton(triggerListener: Boolean, animate: Boolean = true) {
        if (slidingButton == null) return
        active = false
        updateBackgroundDrawable()
        centerText?.text = "SWIPE TO GO ONLINE"
        centerText?.alpha = 1f
        slidingButton?.setImageDrawable(ContextCompat.getDrawable(context, R.drawable.ic_swipe_arrow_red))

        val marginPx = dpToPx(4f)
        currentAnimator?.cancel()
        if (animate) {
            val animator = ObjectAnimator.ofFloat(slidingButton, "x", slidingButton!!.x, marginPx)
            animator.duration = 200
            animator.interpolator = AccelerateDecelerateInterpolator()
            animator.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (triggerListener) {
                        val feedbackConstant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            android.view.HapticFeedbackConstants.CONFIRM
                        } else {
                            android.view.HapticFeedbackConstants.LONG_PRESS
                        }
                        performHapticFeedback(feedbackConstant)
                        onStateChangeListener?.onStateChange(active)
                    }
                }
            })
            currentAnimator = animator
            animator.start()
        } else {
            slidingButton?.x = marginPx
            if (triggerListener) {
                onStateChangeListener?.onStateChange(active)
            }
        }
    }
}
