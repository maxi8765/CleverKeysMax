package tribixbite.cleverkeys.swipe.ctc

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.ln

/** RightSwipe: forced scoring of one spelling must equal the decoder's path rules. */
class CtcWordScorerTest {

    private val alphabet = charArrayOf('a', 'b')

    /** Brute force: every alignment the beam's three moves allow, best log-score. */
    private fun brute(e: CtcEmissions, cols: IntArray): Double {
        var best = Double.NEGATIVE_INFINITY
        fun go(t: Int, j: Int, blankEnded: Boolean, s: Double) {
            if (t == e.frames) { if (j == cols.size && s > best) best = s; return }
            go(t + 1, j, true, s + e.at(t, e.blankIndex))
            if (j < cols.size) go(t + 1, j + 1, false, s + e.at(t, cols[j]))
            if (j > 0 && !blankEnded) go(t + 1, j, false, s + e.at(t, cols[j - 1]))
        }
        go(0, 0, false, 0.0)
        return best
    }

    private fun emissions(frames: Int, seed: Int): CtcEmissions {
        val v = FloatArray(frames * 3)
        for (t in 0 until frames) {
            val hot = (t * 7 + seed) % 3
            for (c in 0 until 3) v[t * 3 + c] = ln(if (c == hot) 0.8 else 0.1).toFloat()
        }
        return CtcEmissions(v, frames, 3)
    }

    @Test
    fun `matches brute force for short spellings, doubled letters included`() {
        val spellings = listOf(intArrayOf(0), intArrayOf(1), intArrayOf(0, 1), intArrayOf(1, 0),
            intArrayOf(0, 0), intArrayOf(1, 1, 0), intArrayOf(0, 1, 1))
        for (frames in 1..6) for (seed in 0..2) {
            val e = emissions(frames, seed)
            for (s in spellings) {
                val want = brute(e, s)
                val got = CtcWordScorer.bestPath(e, s)
                if (want == Double.NEGATIVE_INFINITY) assertThat(got).isEqualTo(Double.NEGATIVE_INFINITY)
                else assertThat(Math.abs(got - want) < 1e-9).isTrue()
            }
        }
    }

    @Test
    fun `apostrophes are dropped and missing letters give no score`() {
        assertThat(CtcWordScorer.columns("ab'", alphabet)!!.toList()).isEqualTo(listOf(0, 1))
        assertThat(CtcWordScorer.columns("abc", alphabet)).isNull()
        assertThat(CtcWordScorer.score(emissions(4, 0), alphabet, "abc", 0.4, 1.0)).isNull()
    }
}
