package tribixbite.cleverkeys.sentencefix

import tribixbite.cleverkeys.StaticContextLm
import kotlin.math.ln
import kotlin.math.max

/**
 * Sentence-level swipe repair: re-pick the words of the current sentence from the readings each
 * swipe produced, when the words the keyboard auto-inserted make a far less likely sentence than
 * another combination of those readings.
 *
 * Pure JVM. The swipe engine decodes one gesture at a time, and [tribixbite.cleverkeys.swipe.SwipeContextRescorer]
 * may only break near-ties from the previous word. Neither can see that "in placing on that"
 * should have been "I'm planning on that": `in` is a fine word after nothing, and `placing` is a
 * fine word after `in`. Only the NEXT word (`on`, which strongly follows `planning`) exposes the
 * mistake, so the repair has to look back over the sentence.
 *
 * ## The search
 *
 * Each word of the sentence is a [SentenceToken]: a TYPED word is fixed; a SWIPED word may be any
 * of its engine candidates. A first-order Viterbi search maximises
 *
 * ```
 * total = Σ over swiped words  SWIPE_WEIGHT · ln(score_c / 1000)
 *       + Σ over all words     LM_WEIGHT    · ln P(w_i | w_{i-1})
 * ```
 *
 * where `score_c` is the engine's within-slate posterior proxy (ints in 0..1000, the same values
 * the bar shows as debug scores) and P comes from a [WordContextLm] (the shipped static bigram
 * model through [forStaticLm]). The first word of the sentence is scored by its unigram.
 *
 * ## What bounds the damage
 *
 * 1. **Margin** — a repair is reported only when its total beats the committed sentence's total
 *    by at least [MIN_GAIN_NATS]. A sentence that is merely unusual keeps its words.
 * 2. **Plausible readings only** — a candidate whose engine score is below
 *    [MIN_SCORE_RATIO] of its slate's top score is never chosen: the swipe itself must have
 *    considered it.
 * 3. **Settled words only** — words at index `>= settledCount` keep their committed reading
 *    (they are still scored, as right context). The caller passes `size - 1` while the sentence
 *    is still being written, because the newest word has no right context yet and the per-swipe
 *    rescorer already handled it.
 * 4. **It only proposes** — the caller shows the repair as a bar chip; nothing is changed until
 *    the user taps it.
 */
object SentenceRepair {

    /** Readings considered per swipe (the bar shows about this many). */
    const val MAX_CANDIDATES = 12

    /** Weight on the swipe evidence, nats per nat. */
    const val SWIPE_WEIGHT = 1.0

    /** Weight on the language model, nats per nat. */
    const val LM_WEIGHT = 1.0

    /** The repaired sentence must be at least this much more likely (e^2.5 ≈ 12×). */
    const val MIN_GAIN_NATS = 2.5

    /** A reading below this fraction of its slate's top score is never chosen. */
    const val MIN_SCORE_RATIO = 0.01

    /** ln of the probability floor for a word the model cannot score. */
    val LOG_FLOOR: Double = ln(1e-7)

    /**
     * Find a better reading of [tokens], or null when the committed words stand.
     *
     * @param settledCount words at index >= this keep their committed reading
     */
    fun repair(
        tokens: List<SentenceToken>,
        lm: WordContextLm,
        settledCount: Int = tokens.size,
    ): SentenceRepairResult? {
        if (tokens.isEmpty() || tokens.none { it is SentenceToken.Swiped }) return null
        val options: List<List<Option>> = tokens.mapIndexed { i, t -> optionsFor(t, i < settledCount) }
        if (options.all { it.size == 1 }) return null

        // Viterbi over the options. best[i][j] = best total ending with option j at word i.
        val best = ArrayList<DoubleArray>(tokens.size)
        val back = ArrayList<IntArray>(tokens.size)
        for (i in options.indices) {
            val cur = options[i]
            val scores = DoubleArray(cur.size)
            val from = IntArray(cur.size)
            for (j in cur.indices) {
                val emit = SWIPE_WEIGHT * cur[j].swipeLogScore
                if (i == 0) {
                    scores[j] = emit + LM_WEIGHT * lm.logProb(null, cur[j].key)
                    from[j] = -1
                } else {
                    val prev = options[i - 1]
                    var bestTotal = Double.NEGATIVE_INFINITY
                    var bestFrom = 0
                    for (k in prev.indices) {
                        val total = best[i - 1][k] + LM_WEIGHT * lm.logProb(prev[k].key, cur[j].key)
                        if (total > bestTotal) {
                            bestTotal = total
                            bestFrom = k
                        }
                    }
                    scores[j] = bestTotal + emit
                    from[j] = bestFrom
                }
            }
            best.add(scores)
            back.add(from)
        }

        // Trace back the best path.
        val last = best.last()
        var j = last.indices.maxByOrNull { last[it] } ?: return null
        val bestTotal = last[j]
        val chosen = IntArray(tokens.size)
        for (i in tokens.indices.reversed()) {
            chosen[i] = j
            j = back[i][j]
        }

        val committedTotal = committedTotal(options, lm)
        val gain = bestTotal - committedTotal
        val changed = tokens.indices.filter { options[it][chosen[it]].index != 0 }
        if (changed.isEmpty() || gain < MIN_GAIN_NATS) return null

        val original = tokens.map { it.word }
        val repaired = tokens.indices.map { i ->
            val option = options[i][chosen[i]]
            if (option.index == 0) original[i] else matchCase(option.surface, original[i], i == 0)
        }
        return SentenceRepairResult(original, repaired, changed, gain)
    }

    /** The committed sentence's total under the same scoring (option 0 everywhere). */
    private fun committedTotal(options: List<List<Option>>, lm: WordContextLm): Double {
        var total = 0.0
        var prev: String? = null
        for (opts in options) {
            val o = opts[0]
            total += SWIPE_WEIGHT * o.swipeLogScore + LM_WEIGHT * lm.logProb(prev, o.key)
            prev = o.key
        }
        return total
    }

    /**
     * The readings word [token] may take. Option 0 is ALWAYS the committed word. A swiped word's
     * committed reading takes its own slate score when it appears in the slate (the usual case:
     * it is the slate's top), or the top score otherwise (the user's commit outranks the slate).
     */
    internal fun optionsFor(token: SentenceToken, mayChange: Boolean): List<Option> = when (token) {
        is SentenceToken.Typed -> listOf(Option(0, token.word, 0.0))
        is SentenceToken.Swiped -> {
            val n = minOf(token.candidates.size, token.scores.size, MAX_CANDIDATES)
            val top = (0 until n).maxOfOrNull { token.scores[it] }?.coerceAtLeast(1) ?: 1
            val committedKey = token.word.lowercase()
            val committedIdx = (0 until n).firstOrNull { token.candidates[it].lowercase() == committedKey }
            val committedScore = committedIdx?.let { token.scores[it] } ?: top
            val out = ArrayList<Option>(n + 1)
            out.add(Option(0, token.word, logScore(committedScore)))
            if (mayChange) {
                val seen = HashSet<String>().apply { add(committedKey) }
                for (c in 0 until n) {
                    val surface = token.candidates[c]
                    val key = surface.lowercase()
                    if (surface.isBlank() || !seen.add(key)) continue
                    if (token.scores[c] < top * MIN_SCORE_RATIO) continue
                    out.add(Option(out.size, surface, logScore(token.scores[c])))
                }
            }
            out
        }
    }

    private fun logScore(score: Int): Double = ln(max(score, 1) / 1000.0)

    /**
     * [surface] cased for the place of the word it replaces. The slate already carries each
     * reading's own case (proper nouns, `I'm`, the shift state), so mid-sentence the surface is
     * used as it is: a capitalised original there (`Tara`) was a proper noun, not a cue to
     * capitalise its replacement (`date`). Only two original casings carry over: ALL CAPS
     * (caps lock) and the capital of the sentence's first word.
     */
    internal fun matchCase(surface: String, original: String, sentenceStart: Boolean): String {
        if (original.count { it.isLetter() } > 1 && original.all { !it.isLetter() || it.isUpperCase() }) {
            return surface.uppercase()
        }
        // "i" and its contractions are always capitalised.
        if (Regex("i(['’](m|ll|d|ve))?").matches(surface)) return surface.replaceFirstChar { 'I' }
        val capitalised = original.firstOrNull()?.isUpperCase() == true
        return if (sentenceStart && capitalised) surface.replaceFirstChar { it.uppercaseChar() } else surface
    }

    /**
     * A [WordContextLm] over the shipped static bigram model. P(w | prev) when the model knows
     * [prev]'s continuations, the unigram P(w) otherwise (sentence start, or an unknown previous
     * word), floored at [LOG_FLOOR] for a word the model does not name.
     */
    fun forStaticLm(lm: StaticContextLm): WordContextLm = WordContextLm { prev, word ->
        val p = if (prev != null && lm.hasContext(prev)) lm.probability(prev, word) else lm.unigram(word)
        if (p > 0f) max(ln(p.toDouble()), LOG_FLOOR) else LOG_FLOOR
    }

    internal class Option(val index: Int, val surface: String, val swipeLogScore: Double) {
        val key: String = surface.lowercase()
    }
}

/** One word of the sentence under repair, as it stands in the editor. */
sealed interface SentenceToken {
    /** The word as committed (and shown) in the editor. */
    val word: String

    /** A word the user typed or picked: never changed. */
    data class Typed(override val word: String) : SentenceToken

    /**
     * A word a swipe auto-inserted, with the engine's readings for that gesture in rank order
     * and their within-slate scores (0..1000).
     */
    data class Swiped(
        override val word: String,
        val candidates: List<String>,
        val scores: List<Int>,
        /** The gesture, opaque here: lets the keyboard score extra words against it. */
        val shape: Any? = null,
    ) : SentenceToken
}

/** ln P([word] | [prev]); [prev] is null at the start of the sentence. Both lowercase. */
fun interface WordContextLm {
    fun logProb(prev: String?, word: String): Double
}

/**
 * A proposed repair: [repaired] differs from [original] at [changedIndices]; it scored
 * [gainNats] above the committed sentence.
 */
data class SentenceRepairResult(
    val original: List<String>,
    val repaired: List<String>,
    val changedIndices: List<Int>,
    val gainNats: Double,
) {
    /**
     * The chip label: the repaired words from the first change to the last (`I'm planning`), or,
     * when that span is longer than [MAX_LABEL_SPAN] words, the changed words alone joined by an
     * ellipsis (`I'm planning … date`), so the chip stays readable in the bar.
     */
    val label: String
        get() {
            val first = changedIndices.first()
            val last = changedIndices.last()
            if (last - first + 1 <= MAX_LABEL_SPAN) return repaired.subList(first, last + 1).joinToString(" ")
            val parts = ArrayList<String>()
            var prev = -2
            for (i in changedIndices) {
                if (parts.isNotEmpty()) parts.add(if (i == prev + 1) " " else " … ")
                parts.add(repaired[i])
                prev = i
            }
            return parts.joinToString("")
        }

    private companion object {
        const val MAX_LABEL_SPAN = 4
    }
}
