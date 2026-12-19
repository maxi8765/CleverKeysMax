package tribixbite.cleverkeys.swipe.ctc

/**
 * RightSwipe: scores any spelling against one swipe's stored CTC emissions, with the same
 * path rules as [CtcBeamDecoder] but no pruning and no frequency term.
 *
 * Why: the sentence fix compares the word on screen with words the language model proposes
 * later. All of them must be judged by the same measure of how well they fit the finger path.
 * The beam's own scores mix in dictionary frequency and pruning, and a proposal never went
 * through the beam at all.
 *
 * The path rules are [CtcBeamDecoder]'s three moves, as a Viterbi (max) over alignments of
 * one fixed spelling instead of a trie:
 *  - blank: stay on the current letter position, mark blank-ended;
 *  - advance: emit the next letter of the spelling (no blank needed between letters,
 *    including a doubled letter);
 *  - repeat: re-emit the current letter, only if the last move was not a blank and at least
 *    one letter has been emitted.
 * A spelling of L letters over T frames costs O(T × L).
 *
 * The result is the decoder's length-adjusted path score `V / max(L,1)^gamma + beta × L`,
 * where V is the best path log-score. Higher is better. The frequency term is left out on
 * purpose: the sentence model judges the words in context.
 */
object CtcWordScorer {

    /** Letter column of each character of [word] in [alphabet], or null if one is missing. */
    fun columns(word: String, alphabet: CharArray): IntArray? {
        val letters = word.lowercase().filter { it != '\'' && it != '’' }
        if (letters.isEmpty()) return null
        val out = IntArray(letters.length)
        for ((i, ch) in letters.withIndex()) {
            val c = alphabet.indexOf(ch)
            if (c < 0) return null
            out[i] = c
        }
        return out
    }

    /** Best path log-score V of the spelling [cols], or -inf if it cannot fit. */
    fun bestPath(emissions: CtcEmissions, cols: IntArray): Double {
        val n = cols.size
        val neg = Double.NEGATIVE_INFINITY
        // State (j, b): j letters emitted, b = last move was a blank.
        var letterEnded = DoubleArray(n + 1) { neg }
        var blankEnded = DoubleArray(n + 1) { neg }
        letterEnded[0] = 0.0 // the root: nothing emitted, not blank-ended
        val blank = emissions.blankIndex
        for (t in 0 until emissions.frames) {
            val nl = DoubleArray(n + 1) { neg }
            val nb = DoubleArray(n + 1) { neg }
            val blankLp = emissions.at(t, blank).toDouble()
            for (j in 0..n) {
                val fromL = letterEnded[j]
                val fromB = blankEnded[j]
                val best = maxOf(fromL, fromB)
                if (best == neg) continue
                // blank
                val b = best + blankLp
                if (b > nb[j]) nb[j] = b
                // advance
                if (j < n) {
                    val a = best + emissions.at(t, cols[j]).toDouble()
                    if (a > nl[j + 1]) nl[j + 1] = a
                }
                // repeat (letter-ended only, after the first letter)
                if (j > 0 && fromL != neg) {
                    val r = fromL + emissions.at(t, cols[j - 1]).toDouble()
                    if (r > nl[j]) nl[j] = r
                }
            }
            letterEnded = nl
            blankEnded = nb
        }
        return maxOf(letterEnded[n], blankEnded[n])
    }

    /** Length-adjusted score of [word], or null when it has no path or a letter is missing. */
    fun score(emissions: CtcEmissions, alphabet: CharArray, word: String, gamma: Double, beta: Double): Double? {
        val cols = columns(word, alphabet) ?: return null
        val v = bestPath(emissions, cols)
        if (v == Double.NEGATIVE_INFINITY) return null
        val len = cols.size
        return v / Math.pow(maxOf(len, 1).toDouble(), gamma) + beta * len
    }
}
