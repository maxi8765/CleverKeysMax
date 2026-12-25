package tribixbite.cleverkeys.gesture

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** [DownSwipeHide]: which swipes hide the keyboard. Keys 100 px wide, rows 150 px tall. */
class DownSwipeHideTest {

    private fun hides(vararg pts: Pair<Float, Float>) = DownSwipeHide.isHideGesture(
        FloatArray(pts.size) { pts[it].first }, FloatArray(pts.size) { pts[it].second }, 100f, 150f,
    )

    @Test
    fun `a straight swipe down two rows hides`() {
        assertThat(hides(500f to 75f, 505f to 200f, 510f to 380f)).isTrue()
    }

    @Test
    fun `a short drop does not hide`() {
        assertThat(hides(500f to 75f, 500f to 200f)).isFalse()
    }

    @Test
    fun `a word swipe that wanders sideways does not hide`() {
        assertThat(hides(500f to 75f, 650f to 200f, 510f to 380f)).isFalse()
    }

    @Test
    fun `going back up on the way does not hide`() {
        assertThat(hides(500f to 75f, 500f to 300f, 500f to 120f, 500f to 400f)).isFalse()
    }
}
