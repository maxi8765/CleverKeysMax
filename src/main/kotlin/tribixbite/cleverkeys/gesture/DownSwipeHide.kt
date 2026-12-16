package tribixbite.cleverkeys.gesture

import kotlin.math.abs

/**
 * RightSwipe: a straight swipe DOWN across the keyboard hides it. Pure JVM.
 *
 * A word swipe that runs straight down through most of the rows is not an English word (it
 * would be a column of letters such as `tgb`), so a path that
 *  - drops at least [MIN_ROWS] key rows from its first point to its last,
 *  - never strays more than [MAX_SIDEWAYS_KEYS] key widths sideways from where it began, and
 *  - never climbs back by more than half a row
 * is read as "hide the keyboard" instead of being decoded as a word.
 */
object DownSwipeHide {

    const val MIN_ROWS = 1.8f
    const val MAX_SIDEWAYS_KEYS = 0.6f

    /**
     * @param xs the path's x coordinates, in order
     * @param ys the path's y coordinates (down is positive), same length
     * @param keyWidth one key's width, px
     * @param rowHeight one row's height, px
     */
    fun isHideGesture(xs: FloatArray, ys: FloatArray, keyWidth: Float, rowHeight: Float): Boolean {
        if (xs.size < 2 || xs.size != ys.size || keyWidth <= 0f || rowHeight <= 0f) return false
        val x0 = xs[0]
        val y0 = ys[0]
        if (ys[ys.size - 1] - y0 < MIN_ROWS * rowHeight) return false
        var lowest = y0
        for (i in xs.indices) {
            if (abs(xs[i] - x0) > MAX_SIDEWAYS_KEYS * keyWidth) return false
            if (ys[i] > lowest) lowest = ys[i]
            if (lowest - ys[i] > rowHeight / 2f) return false
        }
        return true
    }
}
