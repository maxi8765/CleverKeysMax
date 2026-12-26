package tribixbite.cleverkeys.swipe

import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * RightSwipe corner check. A swipe's letters sit where the finger changes direction, plus its
 * start and end (the "alignment points" of Google's gesture-keyboard patents, US 8,843,845 and
 * relatives). A word passes when:
 *  1. every corner of the swipe can be matched, in order, to one of the word's letters whose
 *     key centre lies within [tol] key widths (the first corner to the first letter, the last
 *     to the last), and
 *  2. every corner the word's own key-to-key path needs (a turn sharper than [turnDeg]) has a
 *     swipe corner within [tol] key widths.
 * Tested on 209 recorded test-sentence swipes: at tol 2.0 the intended word passed 175 times,
 * while long My-words entries (Indooroopilly, Turtleman) passed on none of the other swipes.
 */
object SwipeCorners {
    data class P(val x: Double, val y: Double)

    /** Corners of a swipe in keyboard pixels: start, sharp turns, end. */
    fun corners(points: List<P>, keyWidth: Double, turnDeg: Double = 50.0): List<P> {
        if (points.size < 2) return points
        val pts = resample(points, keyWidth * 0.1)
        val k = 3
        val a = DoubleArray(pts.size)
        for (i in k until pts.size - k) a[i] = turn(pts[i - k], pts[i], pts[i + k])
        val out = ArrayList<P>()
        out.add(pts.first())
        var i = k
        while (i < pts.size - k) {
            if (a[i] > turnDeg) {
                var j = i
                while (j + 1 < pts.size - k && a[j + 1] > turnDeg) j++
                var m = i
                for (q in i..j) if (a[q] > a[m]) m = q
                out.add(pts[m])
                i = j + 1
            } else i++
        }
        out.add(pts.last())
        return out
    }

    /** True when [word] explains the swipe's [corners] and the swipe has every corner the word needs. */
    fun passes(word: String, corners: List<P>, keys: Map<Char, P>, keyWidth: Double, tol: Double = 2.0, turnDeg: Double = 50.0): Boolean {
        val seq = ArrayList<P>()
        var last: Char? = null
        for (c in word.lowercase()) {
            val p = keys[c] ?: continue
            if (c == last) continue
            seq.add(p); last = c
        }
        if (seq.isEmpty() || corners.isEmpty()) return false
        val n = corners.size
        val m = seq.size
        val inf = Double.MAX_VALUE
        // dp[i][j]: corners 0..i matched, corner i on letter j, letters in order.
        var prev = DoubleArray(m) { inf }
        val d0 = dist(corners[0], seq[0]) / keyWidth
        if (d0 <= tol) prev[0] = d0
        for (i in 1 until n) {
            val cur = DoubleArray(m) { inf }
            var runMin = inf
            for (j in 0 until m) {
                runMin = min(runMin, prev[j])
                val d = dist(corners[i], seq[j]) / keyWidth
                if (d <= tol && runMin < inf) cur[j] = runMin + d
            }
            prev = cur
        }
        if (prev[m - 1] >= inf) return false
        val required = ArrayList<Int>()
        required.add(0)
        for (j in 1 until m - 1) if (turn(seq[j - 1], seq[j], seq[j + 1]) > turnDeg) required.add(j)
        if (m > 1) required.add(m - 1)
        for (r in required) {
            if (corners.minOf { dist(it, seq[r]) } / keyWidth > tol) return false
        }
        return true
    }

    private fun dist(a: P, b: P) = hypot(a.x - b.x, a.y - b.y)

    private fun turn(a: P, b: P, c: P): Double {
        val v1x = b.x - a.x; val v1y = b.y - a.y
        val v2x = c.x - b.x; val v2y = c.y - b.y
        val n1 = hypot(v1x, v1y); val n2 = hypot(v2x, v2y)
        if (n1 < 1e-6 || n2 < 1e-6) return 0.0
        val cs = max(-1.0, min(1.0, (v1x * v2x + v1y * v2y) / (n1 * n2)))
        return Math.toDegrees(acos(cs))
    }

    private fun resample(pts: List<P>, step: Double): List<P> {
        val out = ArrayList<P>()
        out.add(pts.first())
        var acc = 0.0
        for (i in 1 until pts.size) {
            val a = pts[i - 1]; val b = pts[i]
            val d = dist(a, b)
            if (d == 0.0) continue
            acc += d
            while (acc >= step) {
                val f = 1 - (acc - step) / d
                out.add(P(a.x + (b.x - a.x) * f, a.y + (b.y - a.y) * f))
                acc -= step
            }
        }
        out.add(pts.last())
        return out
    }

}
