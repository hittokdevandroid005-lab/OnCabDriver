package com.oncab.driver.Classes

import android.animation.*
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.ImageView
import androidx.core.content.ContextCompat
import com.oncab.driver.R

class SwipeButton @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : androidx.constraintlayout.widget.ConstraintLayout(context, attrs, defStyleAttr) {

    private var slidingButton: ImageView? = null
    private var initialX: Float = 0f
    private var initialTouchX: Float = 0f
    private var active: Boolean = false
    private var centerText: android.widget.TextView? = null
    private var currentAnimator: ValueAnimator? = null

    private var onStateChangeListener: OnStateChangeListener? = null

    interface OnStateChangeListener {
        fun onStateChange(active: Boolean)
    }

    init {
        init(context)
    }

    private fun init(context: Context) {
        val background = GradientDrawable()
        background.shape = GradientDrawable.RECTANGLE
        background.cornerRadius = 100f
        background.setColor(Color.parseColor("#E0E0E0"))
        setBackground(background)

        centerText = android.widget.TextView(context)
        centerText?.let {
            it.gravity = Gravity.CENTER
            it.text = "SWIPE TO GO ONLINE"
            it.setTextColor(Color.DKGRAY)
            it.textSize = 14f
            val params = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams(
                androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.WRAP_CONTENT,
                androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.WRAP_CONTENT
            )
            params.bottomToBottom = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
            params.topToTop = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
            params.startToStart = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
            params.endToEnd = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
            it.layoutParams = params
            addView(it)
        }

        slidingButton = ImageView(context)
        slidingButton?.let {
            val buttonBackground = GradientDrawable()
            buttonBackground.shape = GradientDrawable.OVAL
            buttonBackground.setColor(Color.WHITE)
            it.background = buttonBackground
            it.setImageDrawable(ContextCompat.getDrawable(context, R.drawable.online_icon))
            it.setPadding(20, 20, 20, 20)

            val params = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams(140, 140)
            params.topToTop = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
            params.bottomToBottom = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
            params.startToStart = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
            params.leftMargin = 10
            params.topMargin = 10
            params.rightMargin = 10
            params.bottomMargin = 10
            it.layoutParams = params

            addView(it)
            it.setOnTouchListener(getButtonTouchListener())
        }
    }

    fun setOnStateChangeListener(listener: OnStateChangeListener) {
        this.onStateChangeListener = listener
    }

    fun setState(active: Boolean, triggerListener: Boolean = true, animate: Boolean = false) {
        this.active = active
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

    private fun getButtonTouchListener(): View.OnTouchListener {
        return View.OnTouchListener { v, event ->
            if (slidingButton == null) return@OnTouchListener false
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

                    val buttonW = if (slidingButton!!.width > 0) slidingButton!!.width else 140
                    val maxScroll = (width - buttonW - 20).toFloat().coerceAtLeast(10f)
                    if (newX < 10f) newX = 10f
                    if (newX > maxScroll) newX = maxScroll

                    slidingButton!!.x = newX

                    val progress = if (maxScroll > 0) newX / maxScroll else 0f
                    if (active) {
                        centerText?.alpha = progress.coerceIn(0.3f, 1f)
                    } else {
                        centerText?.alpha = (1f - progress).coerceIn(0.3f, 1f)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val buttonW = if (slidingButton!!.width > 0) slidingButton!!.width else 140
                    val maxScroll = (width - buttonW - 20).toFloat().coerceAtLeast(10f)
                    if (active) {
                        // Swiping left (less than 60% maxScroll) when Online goes Offline
                        if (slidingButton!!.x < maxScroll * 0.6f) {
                            collapseButton(true, true)
                        } else {
                            expandButton(false, true) // Stay Online
                        }
                    } else {
                        // Swiping right (greater than 40% maxScroll) when Offline goes Online
                        if (slidingButton!!.x > maxScroll * 0.4f) {
                            expandButton(true, true)
                        } else {
                            collapseButton(false, true) // Stay Offline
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
        centerText?.text = "SWIPE TO GO OFFLINE"
        centerText?.alpha = 1f
        (background as GradientDrawable).setColor(Color.parseColor("#4CAF50"))
        slidingButton?.setImageDrawable(ContextCompat.getDrawable(context, R.drawable.ofline_icon))

        val buttonW = slidingButton!!.width
        val maxScroll = (width - buttonW - 20).toFloat().coerceAtLeast(10f)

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
        centerText?.text = "SWIPE TO GO ONLINE"
        centerText?.alpha = 1f
        (background as GradientDrawable).setColor(Color.parseColor("#E0E0E0"))
        slidingButton?.setImageDrawable(ContextCompat.getDrawable(context, R.drawable.online_icon))

        currentAnimator?.cancel()
        if (animate) {
            val animator = ObjectAnimator.ofFloat(slidingButton, "x", slidingButton!!.x, 10f)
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
            slidingButton?.x = 10f
            if (triggerListener) {
                onStateChangeListener?.onStateChange(active)
            }
        }
    }
}
