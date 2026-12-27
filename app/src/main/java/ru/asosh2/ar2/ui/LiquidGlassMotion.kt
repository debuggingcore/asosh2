package ru.asosh2.ar2.ui

import android.annotation.SuppressLint
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator

object LiquidGlassMotion {

    private val pressInterpolator = DecelerateInterpolator(1.8f)
    private val releaseInterpolator = OvershootInterpolator(2.2f)

    @SuppressLint("ClickableViewAccessibility")
    fun attachSwell(
        view: View,
        targetScale: Float = 1.06f,
        elevationBoostDp: Float = 0f,
        haptic: Boolean = true
    ) {
        // без грязных теней от translationZ под полупрозрачным стеклом
        val density = view.resources.displayMetrics.density
        val boostPx = elevationBoostDp * density

        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (haptic) {
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                    v.animate().cancel()
                    val anim = v.animate()
                        .scaleX(targetScale)
                        .scaleY(targetScale)
                        .setDuration(110L)
                        .setInterpolator(pressInterpolator)
                    if (boostPx > 0f) anim.translationZ(boostPx)
                    anim.start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().cancel()
                    val anim = v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(250L)
                        .setInterpolator(releaseInterpolator)
                    if (boostPx > 0f) anim.translationZ(0f)
                    anim.start()
                }
            }
            false
        }
    }

    fun pulse(view: View, peakScale: Float = 1.05f) {
        view.animate().cancel()
        view.animate()
            .scaleX(peakScale)
            .scaleY(peakScale)
            .setDuration(90L)
            .setInterpolator(pressInterpolator)
            .withEndAction {
                view.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(240L)
                    .setInterpolator(releaseInterpolator)
                    .start()
            }
            .start()
    }
}
