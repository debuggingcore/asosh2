package ru.asosh2.ar2.ui

import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.TextView

/**
 * Контроллер сегментированных вкладок со скользящей стеклянной линзой (как GlassTabs в iOS).
 */
class GlassLensTabs(
    private val lens: View,
    private val items: Map<Int, TextView>,
    private val activeTextColor: Int,
    private val inactiveTextColor: Int
) {
    private var lastSelectedKey: Int? = null
    private val slideInterpolator = OvershootInterpolator(1.15f)

    fun select(key: Int, animate: Boolean = true) {
        val target = items[key]
        items.forEach { (itemKey, view) ->
            view.setTextColor(if (itemKey == key) activeTextColor else inactiveTextColor)
        }

        if (target == null || target.visibility != View.VISIBLE) {
            lens.visibility = View.INVISIBLE
            lastSelectedKey = null
            return
        }

        val moveLens = {
            if (target.width > 0 && target.height > 0) {
                val targetX = target.left.toFloat()
                val targetW = target.width
                val targetH = target.height

                val lp = lens.layoutParams as FrameLayout.LayoutParams
                val sizeChanged = lp.width != targetW || lp.height != targetH
                if (sizeChanged) {
                    lp.width = targetW
                    lp.height = targetH
                    lens.layoutParams = lp
                }

                val wasHidden = lens.visibility != View.VISIBLE
                lens.visibility = View.VISIBLE

                if (!animate || wasHidden || lastSelectedKey == null) {
                    lens.animate().cancel()
                    lens.translationX = targetX
                    lens.scaleX = 1f
                    lens.scaleY = 1f
                } else if (lastSelectedKey != key || sizeChanged) {
                    lens.animate().cancel()
                    // во время полета линза чуть увеличивается как капля стекла
                    lens.scaleX = 1.07f
                    lens.scaleY = 1.12f
                    lens.animate()
                        .translationX(targetX)
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(280L)
                        .setInterpolator(slideInterpolator)
                        .start()
                    LiquidGlassMotion.pulse(target, 1.05f)
                }
                lastSelectedKey = key
            }
        }

        if (target.width > 0) {
            moveLens()
        } else {
            target.post { moveLens() }
        }
    }

    fun refreshLayout() {
        val key = lastSelectedKey ?: return
        val target = items[key] ?: return
        target.post {
            if (target.width > 0 && target.visibility == View.VISIBLE) {
                val lp = lens.layoutParams as FrameLayout.LayoutParams
                lp.width = target.width
                lp.height = target.height
                lens.layoutParams = lp
                lens.translationX = target.left.toFloat()
                lens.visibility = View.VISIBLE
            }
        }
    }
}
