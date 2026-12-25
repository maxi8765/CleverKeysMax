package tribixbite.cleverkeys.sentencefix

/**
 * Scores whole sentences with a language model: the natural log of each sentence's
 * probability (summed over its tokens), or null when the model cannot run.
 */
fun interface SentenceScorer {
    fun logProbs(sentences: List<String>): DoubleArray?
}

/**
 * Sentence repair checked by a real language model (SmolLM2 through [OrtSentenceScorer]).
 * Pure JVM apart from the [SentenceScorer] it is given.
 *
 * The bigram search ([SentenceRepair]) only sees one word of context at a time. Here a small set
 * of candidate sentences is built from the swipes' own readings and the language model reads
 * each one whole:
 *
 * 1. Candidates. The committed sentence; every single-word change of a settled swiped word to
 *    another of its readings (the [MAX_SINGLES] that the bigram model likes best); every pair
 *    of such changes on neighbouring words; and the bigram search's own answer, if any.
 * 2. Score. Language model log-probability of the sentence + [SWIPE_WEIGHT] × the swipe
 *    log-score of each reading used + the [SentenceFixMemory] bonus for corrections the user
 *    accepted before.
 * 3. Margin. The best candidate is offered only if it beats the committed sentence by
 *    [MIN_GAIN_NATS].
 *
 * Words are joined by single spaces for scoring; the caller applies the change to the editor
 * text word by word ([SentenceText.planEdit]), so the user's own punctuation is kept.
 */
object LlmSentenceRepair {

    const val MAX_SINGLES = 6

    /** The least the language model alone must gain from each changed word. */
    const val LM_MIN_GAIN_NATS = 2.5
    const val SWIPE_WEIGHT = 0.5
    const val MIN_GAIN_NATS = 2.0
    const val MAX_ROUNDS = 3

    fun repair(
        tokens: List<SentenceToken>,
        settledCount: Int,
        scorer: SentenceScorer,
        bigram: WordContextLm,
        memory: SentenceFixMemory?,
        seed: SentenceRepairResult? = null,
        /**
         * Per word, the language model's own next-word guesses there (lowercase word to ln P),
         * or null. Used only to choose which single changes are worth scoring as sentences.
         */
        priors: List<Map<String, Double>?>? = null,
        /** Rounds of extending the best reading (see below). */
        rounds: Int = MAX_ROUNDS,
        /** How much better (nats) the new sentence must score; the user's setting. */
        minGain: Double = MIN_GAIN_NATS,
        /** How much the swipe-shape fit counts against the language model; the user's setting. */
        swipeWeight: Double = SWIPE_WEIGHT,
        /**
         * Builds the text to score from each word's chosen spelling, keeping the user's own
         * punctuation and spacing between words; null joins the words with single spaces.
         */
        render: ((List<String>) -> String)? = null,
    ): SentenceRepairResult? {
        if (tokens.size < 2 || tokens.none { it is SentenceToken.Swiped }) return null
        val options = tokens.mapIndexed { i, t -> SentenceRepair.optionsFor(t, i < settledCount) }
        val committed = options.map { it[0] }
        val committedWords = tokens.map { it.word }

        // Single changes, ranked by how much the bigram model's local score improves.
        data class Single(val at: Int, val option: SentenceRepair.Option, val delta: Double)
        val singles = ArrayList<Single>()
        for (i in options.indices) {
            for (o in options[i].drop(1)) {
                val prev = if (i > 0) committed[i - 1].key else null
                val next = committed.getOrNull(i + 1)?.key
                val p = priors?.getOrNull(i)
                val floor = p?.values?.minOrNull()?.minus(2.0) ?: 0.0
                fun local(key: String, swipe: Double): Double =
                    bigram.logProb(prev, key) + (next?.let { bigram.logProb(key, it) } ?: 0.0) + swipe +
                        (p?.let { it[key] ?: floor } ?: 0.0)
                singles.add(Single(i, o, local(o.key, o.swipeLogScore) - local(committed[i].key, committed[i].swipeLogScore)))
            }
        }
        val top = singles.sortedByDescending { it.delta }.take(MAX_SINGLES)

        // Candidate readings: index per word into options (0 = committed).
        val candidates = LinkedHashSet<List<Int>>()
        val base = List(tokens.size) { 0 }
        candidates.add(base)
        for (s in top) candidates.add(base.toMutableList().also { it[s.at] = s.option.index })
        for (a in top) for (b in top) {
            if (b.at == a.at + 1) {
                candidates.add(base.toMutableList().also { it[a.at] = a.option.index; it[b.at] = b.option.index })
            }
        }
        if (seed != null && seed.original == committedWords) {
            val pick = options.mapIndexed { i, opts ->
                opts.firstOrNull { it.key == seed.repaired[i].lowercase() }?.index ?: 0
            }
            candidates.add(pick)
        }
        // Score in rounds: after each round, the best sentence so far is extended by every
        // further single change and neighbouring pair (so three separate fixes, such as
        // "I'm planning ... date", are reached in a few rounds without scoring every combination).
        val scored = LinkedHashMap<List<Int>, Double>()
        val lmOnly = HashMap<List<Int>, Double>()
        fun total(pick: List<Int>, lmScore: Double): Double {
            var t = lmScore
            var prev: String? = null
            for ((i, j) in pick.withIndex()) {
                val o = options[i][j]
                t += swipeWeight * o.swipeLogScore
                if (j != 0) t += memory?.bonus(prev, o.key) ?: 0.0
                prev = o.key
            }
            return t
        }
        fun scoreAll(picks: Collection<List<Int>>): Boolean {
            val fresh = picks.filter { it !in scored }
            if (fresh.isEmpty()) return true
            val sentences = fresh.map { pick ->
                val words = pick.mapIndexed { i, j -> options[i][j].surface }
                render?.invoke(words) ?: words.joinToString(" ")
            }
            val lm = scorer.logProbs(sentences) ?: return false
            fresh.forEachIndexed { k, pick -> scored[pick] = total(pick, lm[k]); lmOnly[pick] = lm[k] }
            return true
        }
        if (!scoreAll(candidates)) return null
        repeat(rounds - 1) {
            val lead = scored.maxByOrNull { it.value }!!.key
            val more = LinkedHashSet<List<Int>>()
            for (a in top) {
                if (lead[a.at] != 0) continue
                val one = lead.toMutableList().also { it[a.at] = a.option.index }
                more.add(one)
                for (b in top) if (b.at == a.at + 1 && lead[b.at] == 0) {
                    more.add(one.toMutableList().also { it[b.at] = b.option.index })
                }
            }
            if (more.isEmpty() || !scoreAll(more)) return@repeat
        }
        val baseTotal = scored[base]!!
        val bestEntry = scored.maxByOrNull { it.value }!!
        if (bestEntry.key == base || bestEntry.value - baseTotal < minGain) return null
        // Each changed word must earn its place: compared with the same sentence keeping the
        // original word there, it must still gain the margin. A big fix elsewhere cannot carry
        // a change that adds almost nothing ("if" earns it; a "this" to "that" riding along
        // does not). Drop the weakest such change and check again until all qualify.
        var pick = bestEntry.key
        while (true) {
            val total = scored[pick] ?: break
            var weakest = -1
            var weakestGain = Double.POSITIVE_INFINITY
            for (k in pick.indices) {
                if (pick[k] == 0) continue
                val keep = pick.toMutableList().also { it[k] = 0 }
                if (keep !in scored && !scoreAll(listOf(keep))) return null
                // The language model itself must prefer the change by LM_MIN_GAIN_NATS: the swipe
                // shape alone ("milk" read as "mill", "mast" as "mat") never rewrites a word.
                // A change the user taught (memory bonus) is exempt.
                val lmGain = lmOnly[pick]!! - lmOnly[keep]!!
                val prevKey = if (k > 0) options[k - 1][pick[k - 1]].key else null
                val taught = (memory?.bonus(prevKey, options[k][pick[k]].key) ?: 0.0) > 0.0
                val gain = if (lmGain < LM_MIN_GAIN_NATS && !taught) Double.NEGATIVE_INFINITY else total - scored[keep]!!
                if (gain < weakestGain) { weakestGain = gain; weakest = k }
            }
            if (weakest < 0 || weakestGain >= minGain) break
            pick = pick.toMutableList().also { it[weakest] = 0 }
        }
        val bestTotal = scored[pick] ?: return null
        if (pick == base || bestTotal - baseTotal < minGain) return null
        val changed = pick.indices.filter { pick[it] != 0 }
        val repaired = pick.mapIndexed { i, j ->
            if (j == 0) committedWords[i] else SentenceRepair.matchCase(options[i][j].surface, committedWords[i], i == 0)
        }
        return SentenceRepairResult(committedWords, repaired, changed, bestTotal - baseTotal)
    }
}
