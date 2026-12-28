package tribixbite.cleverkeys

import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * RightSwipe word choice (spec: Swipe Geometry, Tap Geometry, plan 28 Dec 2026). Pure JVM.
 *
 *   Total(w) = (1 − α) · C(w) + α · G(w) + B(w)          (all in nats)
 *
 * C: context, ln P(w | previous word) from the static n-gram (callers pass it in).
 * G (swipe): S_ctc + 0.25 · S_vertex + 0.5 · S_dtw, fitted on 209 recorded swipes.
 * G (tap): − slip cost.
 * B: learning bonus (corrections and remembered swipes).
 */
object RsWordChooser {
    data class P(val x: Double, val y: Double)

    /** Everything the swipe geometry needs, in keyboard pixels. */
    class SwipeEvidence(
        val emissions: tribixbite.cleverkeys.swipe.ctc.CtcEmissions,
        val alphabet: CharArray,
        val centres: Map<Char, P>,
        val trace: List<P>,
        val keyWidth: Double,
        /** Corner threshold for this keyboard ([turnThreshold]). */
        val turnDeg: Double = TURN_DEG,
    ) {
        val corners: List<P> by lazy { corners(trace, keyWidth, turnDeg) }
    }

    /**
     * The corner threshold for vertical offset [v] (fraction of the row height): half the turn a
     * swipe makes through neighbouring offset keys, max(15°, atan(v · H / W)), with H the row
     * height and W the key width. At no offset it is the 15° fitted on Ian's recordings.
     */
    fun turnThreshold(v: Double, rowHeight: Double, keyWidth: Double): Double =
        if (v <= 0.0 || keyWidth <= 0.0) TURN_DEG
        else max(TURN_DEG, Math.toDegrees(kotlin.math.atan(v * rowHeight / keyWidth)))

    const val GAMMA = 0.4056
    const val BETA = 0.9866
    const val W_VERTEX = 0.25
    const val W_DTW = 0.5
    const val SIGMA_KEYS = 0.8
    const val MATCH_TOL_KEYS = 2.0
    const val TURN_DEG = 15.0
    const val MISS = -10.0
    const val CONTEXT_FLOOR = 1e-7

    // ── swipe geometry ──────────────────────────────────────────────────────────

    /** Best-path CTC log probability of [word] through the emissions (blank last), or null. */
    fun forcedViterbi(e: tribixbite.cleverkeys.swipe.ctc.CtcEmissions, alphabet: CharArray, word: String): Double? {
        val labels = ArrayList<Int>()
        for (ch in word.lowercase()) {
            val i = alphabet.indexOf(ch)
            if (i < 0) continue
            labels.add(i)
        }
        if (labels.isEmpty() || e.frames == 0) return null
        val blank = e.blankIndex
        val ext = IntArray(labels.size * 2 + 1) { if (it % 2 == 0) blank else labels[it / 2] }
        val s = ext.size
        val neg = -1e30
        var a = DoubleArray(s) { neg }
        a[0] = e.at(0, blank).toDouble()
        if (s > 1) a[1] = e.at(0, ext[1]).toDouble()
        for (t in 1 until e.frames) {
            val b = DoubleArray(s) { neg }
            for (j in 0 until s) {
                var m = a[j]
                if (j >= 1) m = max(m, a[j - 1])
                if (j >= 2 && ext[j] != blank && ext[j] != ext[j - 2]) m = max(m, a[j - 2])
                if (m > neg / 2) b[j] = m + e.at(t, ext[j])
            }
            a = b
        }
        val v = max(a[s - 1], if (s >= 2) a[s - 2] else neg)
        return if (v < neg / 2) null else v
    }

    fun ctcScore(ev: SwipeEvidence, word: String): Double? {
        val v = forcedViterbi(ev.emissions, ev.alphabet, word) ?: return null
        val len = word.length.coerceAtLeast(1)
        return v / len.toDouble().pow(GAMMA) + BETA * len
    }

    private fun dist(a: P, b: P) = hypot(a.x - b.x, a.y - b.y)

    private fun turn(a: P, b: P, c: P): Double {
        val v1x = b.x - a.x; val v1y = b.y - a.y; val v2x = c.x - b.x; val v2y = c.y - b.y
        val n1 = hypot(v1x, v1y); val n2 = hypot(v2x, v2y)
        if (n1 < 1e-6 || n2 < 1e-6) return 0.0
        return Math.toDegrees(acos(((v1x * v2x + v1y * v2y) / (n1 * n2)).coerceIn(-1.0, 1.0)))
    }

    private fun resampleByStep(pts: List<P>, step: Double): List<P> {
        val out = ArrayList<P>(); out.add(pts.first())
        var acc = 0.0
        for (i in 1 until pts.size) {
            val a = pts[i - 1]; val b = pts[i]; val d = dist(a, b)
            if (d == 0.0) continue
            acc += d
            while (acc >= step) {
                val f = 1 - (acc - step) / d
                out.add(P(a.x + (b.x - a.x) * f, a.y + (b.y - a.y) * f)); acc -= step
            }
        }
        out.add(pts.last()); return out
    }

    /** Swipe corners: start, every turn sharper than [turnDeg] (local peak), end. */
    fun corners(trace: List<P>, keyWidth: Double, turnDeg: Double = TURN_DEG): List<P> {
        if (trace.size < 2) return trace
        val p = resampleByStep(trace, keyWidth * 0.1)
        val k = 3
        val a = DoubleArray(p.size)
        for (i in k until p.size - k) a[i] = turn(p[i - k], p[i], p[i + k])
        val out = ArrayList<P>(); out.add(p.first())
        var i = k
        while (i < p.size - k) {
            if (a[i] > turnDeg) {
                var j = i
                while (j + 1 < p.size - k && a[j + 1] > turnDeg) j++
                var m = i
                for (q in i..j) if (a[q] > a[m]) m = q
                out.add(p[m]); i = j + 1
            } else i++
        }
        out.add(p.last()); return out
    }

    private fun keyPath(word: String, centres: Map<Char, P>): List<P> {
        val seq = ArrayList<P>(); var last: Char? = null
        for (c in word.lowercase()) {
            val pt = centres[c] ?: continue
            if (c == last) continue
            seq.add(pt); last = c
        }
        return seq
    }

    /** Corner score: −Σ ½(d/σ)² over the in-order corner-to-letter match and the word's own turns. */
    fun vertexScore(ev: SwipeEvidence, word: String): Double {
        val seq = keyPath(word, ev.centres)
        val cs = ev.corners
        val n = cs.size; val m = seq.size
        if (m == 0 || n == 0) return MISS
        val kw = ev.keyWidth; val sig = SIGMA_KEYS
        fun cost(d: Double) = 0.5 * (d / kw / sig).pow(2)
        val inf = Double.MAX_VALUE
        var prev = DoubleArray(m) { inf }
        val d0 = dist(cs[0], seq[0])
        if (d0 / kw <= MATCH_TOL_KEYS) prev[0] = cost(d0)
        for (i in 1 until n) {
            val cur = DoubleArray(m) { inf }
            var run = inf
            for (j in 0 until m) {
                run = min(run, prev[j])
                val d = dist(cs[i], seq[j])
                if (d / kw <= MATCH_TOL_KEYS && run < inf) cur[j] = run + cost(d)
            }
            prev = cur
        }
        if (prev[m - 1] >= inf) return MISS
        var total = prev[m - 1]
        val required = ArrayList<Int>(); required.add(0)
        for (j in 1 until m - 1) if (turn(seq[j - 1], seq[j], seq[j + 1]) > ev.turnDeg) required.add(j)
        if (m > 1) required.add(m - 1)
        for (r in required) {
            val d = cs.minOf { dist(it, seq[r]) }
            if (d / kw > MATCH_TOL_KEYS) return MISS
            total += cost(d)
        }
        return -total
    }

    private fun resampleN(pts: List<P>, n: Int): List<P> {
        val cum = DoubleArray(pts.size)
        for (i in 1 until pts.size) cum[i] = cum[i - 1] + dist(pts[i - 1], pts[i])
        val tot = cum.last()
        if (tot == 0.0) return List(n) { pts.first() }
        val out = ArrayList<P>(n); var j = 0
        for (i in 0 until n) {
            val t = tot * i / (n - 1)
            while (j < pts.size - 2 && cum[j + 1] < t) j++
            val seg = cum[j + 1] - cum[j]
            val f = if (seg > 0) (t - cum[j]) / seg else 0.0
            out.add(P(pts[j].x + (pts[j + 1].x - pts[j].x) * f, pts[j].y + (pts[j + 1].y - pts[j].y) * f))
        }
        return out
    }

    /** Shape score: −mean ½(d/σ)² along Sakoe-Chiba banded DTW of 32-point resamplings. */
    fun dtwScore(ev: SwipeEvidence, word: String, n: Int = 32, band: Double = 0.2): Double {
        var seq = keyPath(word, ev.centres)
        if (seq.isEmpty() || ev.trace.size < 2) return MISS
        if (seq.size == 1) seq = listOf(seq[0], seq[0])
        val a = resampleN(ev.trace, n); val b = resampleN(seq, n)
        val r = max(1, (band * n).toInt())
        val inf = Double.MAX_VALUE
        val c = Array(n) { DoubleArray(n) { inf } }
        val kw = ev.keyWidth
        for (i in 0 until n) {
            for (j in max(0, i - r)..min(n - 1, i + r)) {
                val cost = 0.5 * (dist(a[i], b[j]) / kw / SIGMA_KEYS).pow(2)
                if (i == 0 && j == 0) { c[i][j] = cost; continue }
                var best = inf
                if (i > 0) best = min(best, c[i - 1][j])
                if (j > 0) best = min(best, c[i][j - 1])
                if (i > 0 && j > 0) best = min(best, c[i - 1][j - 1])
                if (best < inf) c[i][j] = best + cost
            }
        }
        return if (c[n - 1][n - 1] >= inf) MISS else -c[n - 1][n - 1] / n
    }

    /** G(w) for a swipe, or null when the word cannot be spelled through the emissions. */
    fun swipeGeometry(ev: SwipeEvidence, word: String): Double? {
        val ctc = ctcScore(ev, word) ?: return null
        return ctc + W_VERTEX * vertexScore(ev, word) + W_DTW * dtwScore(ev, word)
    }

    // ── tap geometry ────────────────────────────────────────────────────────────

    /** One tapped letter: the letter typed and, when known, where the finger landed. */
    data class Tap(val letter: Char, val at: P?)

    const val COST_NEIGHBOUR = 2.0
    const val COST_SWAP = 2.5
    const val COST_EXTRA_NEAR = 2.5
    const val COST_MISSED = 3.0
    /** Keys whose centres are within this many key widths are neighbours. */
    const val NEIGHBOUR_KEYS = 1.6

    private fun neighbours(a: Char, b: Char, centres: Map<Char, P>, kw: Double): Boolean {
        val pa = centres[a] ?: return false; val pb = centres[b] ?: return false
        return a != b && dist(pa, pb) / kw <= NEIGHBOUR_KEYS
    }

    /**
     * Words one slip away from [typed] (spec slip table) with their costs in nats, filtered by
     * [isWord]. The touch point of a substituted letter moves its cost: ½(d_new/σ)² − ½(d_typed/σ)²
     * is added, so a tap near the candidate letter makes it cheaper (never below 0.5 nats).
     */
    fun tapSlips(
        typed: List<Tap>,
        centres: Map<Char, P>,
        keyWidth: Double,
        isWord: (String) -> Boolean,
        alphabet: String = "abcdefghijklmnopqrstuvwxyz",
    ): Map<String, Double> {
        val word = String(typed.map { it.letter.lowercaseChar() }.toCharArray())
        val out = HashMap<String, Double>()
        fun offer(w: String, cost: Double) {
            if (w == word || w.isEmpty() || !isWord(w)) return
            val old = out[w]
            if (old == null || cost < old) out[w] = cost
        }
        val sig = SIGMA_KEYS * keyWidth
        for (i in word.indices) {
            for (c in alphabet) {
                if (!neighbours(word[i], c, centres, keyWidth)) continue
                var cost = COST_NEIGHBOUR
                val tap = typed[i].at
                val pc = centres[c]; val pt = centres[word[i]]
                if (tap != null && pc != null && pt != null) {
                    cost += 0.5 * (dist(tap, pc) / sig).pow(2) - 0.5 * (dist(tap, pt) / sig).pow(2)
                }
                offer(word.substring(0, i) + c + word.substring(i + 1), max(0.5, cost))
            }
        }
        for (i in 0 until word.length - 1) {
            if (word[i] == word[i + 1]) continue
            offer(word.substring(0, i) + word[i + 1] + word[i] + word.substring(i + 2), COST_SWAP)
        }
        // An extra letter counts only when doubled or a neighbour of the letter beside it: a tap
        // is never more than one key out (Ian, 28 Dec 2026), so a stray far tap is no slip.
        for (i in word.indices) {
            val without = word.substring(0, i) + word.substring(i + 1)
            val near = (i > 0 && (word[i] == word[i - 1] || neighbours(word[i], word[i - 1], centres, keyWidth))) ||
                (i < word.length - 1 && (word[i] == word[i + 1] || neighbours(word[i], word[i + 1], centres, keyWidth)))
            if (near) offer(without, COST_EXTRA_NEAR)
        }
        for (i in 0..word.length) for (c in alphabet) {
            offer(word.substring(0, i) + c + word.substring(i), COST_MISSED)
        }
        return out
    }

    // ── context and the total ───────────────────────────────────────────────────

    /** C(w) in nats from a probability, floored. */
    fun context(p: Double): Double = ln(max(p, CONTEXT_FLOOR))

    data class Scored(val word: String, val total: Double, val context: Double, val geometry: Double, val bonus: Double)

    /** Scores [geometry] candidates by the total; best first. */
    fun rank(
        geometry: Map<String, Double>,
        alpha: Double,
        contextOf: (String) -> Double,
        bonusOf: (String) -> Double,
    ): List<Scored> = geometry.map { (w, g) ->
        val c = contextOf(w); val b = bonusOf(w)
        Scored(w, (1 - alpha) * c + alpha * g + b, c, g, b)
    }.sortedByDescending { it.total }
}
