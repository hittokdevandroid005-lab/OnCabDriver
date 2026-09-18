package com.oncab.driver.Classes

import android.animation.*
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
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
    private var initialButtonWidth: Int = 0
    private var centerText: android.widget.TextView? = null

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
            buttonBackground.setColor(Color.WHITE) // Changed to White for better contrast
            it.background = buttonBackground
            it.setImageDrawable(ContextCompat.getDrawable(context, R.drawable.online_icon))
            it.setPadding(20, 20, 20, 20) // Reduced padding for larger icon visibility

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

    fun setState(active: Boolean, triggerListener: Boolean = true) {
        this.active = active
        if (active) {
            expandButton(triggerListener)
        } else {
            collapseButton(triggerListener)
        }
    }

    private fun getButtonTouchListener(): OnTouchListener {
        return OnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialTouchX = event.rawX
                    initialX = slidingButton!!.x
                    // Haptic feedback for touch
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val deltaX = event.rawX - initialTouchX
                    var newX = initialX + deltaX
                    
                    // Constrain within bounds
                    val maxScroll = (width - slidingButton!!.width - 20).toFloat() // Account for margins
                    if (newX < 10) newX = 10f
                    if (newX > maxScroll) newX = maxScroll
                    
                    slidingButton!!.x = newX
                    
                    // Subtle opacity change based on progress
                    val progress = newX / maxScroll
                    if (active) {
                        centerText?.alpha = progress.coerceIn(0.3f, 1f)
                    } else {
                        centerText?.alpha = (1f - progress).coerceIn(0.3f, 1f)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val maxScroll = (width - slidingButton!!.width - 20).toFloat()
                    if (active) {
                        // If already Online, need to swipe back to Offline (left)
                        if (slidingButton!!.x < maxScroll * 0.4) {
                            collapseButton(true)
                        } else {
                            expandButton(false) // Stay Online
                        }
                    } else {
                        // If Offline, need to swipe to Online (right)
                        if (slidingButton!!.x > maxScroll * 0.6) {
                            expandButton(true)
                        } else {
                            collapseButton(false) // Stay Offline
                        }
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun expandButton(triggerListener: Boolean) {
        val maxScroll = (width - slidingButton!!.width - 20).toFloat()
        val animator = ObjectAnimator.ofFloat(slidingButton, "x", slidingButton!!.x, maxScroll)
        animator.duration = 200
        animator.interpolator = AccelerateDecelerateInterpolator()
        animator.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                active = true
                centerText?.text = "SWIPE TO GO OFFLINE"
                centerText?.alpha = 1f
                (background as GradientDrawable).setColor(Color.parseColor("#4CAF50"))
                slidingButton?.setImageDrawable(ContextCompat.getDrawable(context, R.drawable.ofline_icon))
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
        animator.start()
    }

    private fun collapseButton(triggerListener: Boolean) {
        val animator = ObjectAnimator.ofFloat(slidingButton, "x", slidingButton!!.x, 10f)
        animator.duration = 200
        animator.interpolator = AccelerateDecelerateInterpolator()
        animator.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                active = false
                centerText?.text = "SWIPE TO GO ONLINE"
                centerText?.alpha = 1f
                (background as GradientDrawable).setColor(Color.parseColor("#E0E0E0"))
                slidingButton?.setImageDrawable(ContextCompat.getDrawable(context, R.drawable.online_icon))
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
        animator.start()
    }
}
