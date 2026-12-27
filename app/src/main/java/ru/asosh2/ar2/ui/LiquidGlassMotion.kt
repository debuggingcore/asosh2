package ru.asosh2.ar2.ui

import android.annotation.SuppressLint
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator

object LiquidGlassMotion {

    private val pressInterpolator = DecelerateInterpolator(1.8f)
    private val releaseInterpolator = OvershootInterpolator(2.4f)

    /**
     * Вешает эффект нажатия как в iOS liquid glass:
     * элемент плавно увеличивается, приподнимается и пружинит обратно.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun attachSwell(
        view: View,
        targetScale: Float = 1.07f,
        elevationBoostDp: Float = 6f,
        haptic: Boolean = true
    ) {
        val density = view.resources.displayMetrics.density
        val baseElevation = view.elevation
        val boostedElevation = baseElevation + elevationBoostDp * density

        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (haptic) {
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                    v.animate().cancel()
                    v.animate()
                        .scaleX(targetScale)
                        .scaleY(targetScale)
                        .translationZ(boostedElevation - baseElevation)
                        .alpha(0.94f)
                        .setDuration(110L)
                        .setInterpolator(pressInterpolator)
                        .start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().cancel()
                    v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .translationZ(0f)
                        .alpha(1f)
                        .setDuration(260L)
                        .setInterpolator(releaseInterpolator)
                        .start()
                }
            }
            // false чтобы обычные клики и скролл продолжали работать
            false
        }
    }

    /**
     * Короткий пружинный отскок при программном переключении (например табы или смена темы).
     */
    fun pulse(view: View, peakScale: Float = 1.06f) {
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
