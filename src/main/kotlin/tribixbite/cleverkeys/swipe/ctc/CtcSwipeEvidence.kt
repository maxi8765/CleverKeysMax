package tribixbite.cleverkeys.swipe.ctc

/**
 * RightSwipe: one swipe's CTC letter scores, kept so later words can be scored against the
 * same finger movement ([CtcWordScorer]). About 3.5 KB for a 32-frame, 27-class swipe; held
 * only for the words of the current sentence.
 */
class CtcSwipeEvidence(
    val emissions: CtcEmissions,
    val alphabet: CharArray,
    val gamma: Double,
    val beta: Double,
) {
    /** Length-adjusted path score per word (higher is better); words that cannot fit are left out. */
    fun fit(words: Collection<String>): Map<String, Double> {
        val out = LinkedHashMap<String, Double>()
        for (w in words) {
            val s = CtcWordScorer.score(emissions, alphabet, w, gamma, beta) ?: continue
            out[w] = s
        }
        return out
    }

    /**
     * RightSwipe: shape-only fit, the path score without the per-letter length bonus
     * (beta x L). Used to judge words from My words, where that bonus let long words win
     * swipes they do not fit.
     */
    fun shapeFit(words: Collection<String>): Map<String, Double> {
        val out = LinkedHashMap<String, Double>()
        for (w in words) {
            val s = CtcWordScorer.score(emissions, alphabet, w, gamma, 0.0) ?: continue
            out[w] = s
        }
        return out
    }
}
