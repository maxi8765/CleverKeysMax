package tribixbite.cleverkeys.sentencefix

/**
 * What the user has taught the keyboard by accepting sentence fixes. Pure JVM; the caller loads
 * and saves the [entries] (the IME keeps them in its own SharedPreferences file).
 *
 * Each accepted fix of a swiped word records `(previous word, wrong word) -> right word`, with a
 * count. The memory is then used two ways:
 *
 * 1. At swipe time ([preferred]): when a new swipe's top reading is a word the user has
 *    corrected after the same previous word, and the corrected word is one of that swipe's own
 *    readings, the corrected word is put first, so it is the word typed. (`in` -> `I'm` at the
 *    start of a sentence, `placing` -> `planning` after `I'm`.)
 * 2. In the sentence repair ([bonus]): a remembered `(previous, right)` pair adds
 *    [BONUS_NATS_PER_USE] per accepted fix (up to [MAX_BONUS_NATS]) to that reading, so the same
 *    fix is offered sooner.
 *
 * Words are stored lowercase; the sentence start is the previous word "" (empty).
 * Bounded at [MAX_ENTRIES]; the least used entries go first.
 */
class SentenceFixMemory(initial: Map<String, Int> = emptyMap()) {

    private val counts = LinkedHashMap<String, Int>(initial)

    /** The stored entries (`prev|wrong|right` -> count), for saving. */
    val entries: Map<String, Int> get() = counts

    /**
     * Record one accepted fix: every changed word of [repair] whose token was swiped. Returns
     * true when anything was recorded (the caller saves).
     */
    fun recordRepair(tokens: List<SentenceToken>, repair: SentenceRepairResult): Boolean {
        var changed = false
        for (i in repair.changedIndices) {
            if (tokens.getOrNull(i) !is SentenceToken.Swiped) continue
            val prev = if (i == 0) "" else repair.repaired[i - 1]
            changed = record(prev, repair.original[i], repair.repaired[i]) || changed
        }
        return changed
    }

    /** Record that after [prev] the user wanted [right] where the swipe typed [wrong]. */
    fun record(prev: String, wrong: String, right: String): Boolean {
        val w = wrong.lowercase()
        val r = right.lowercase()
        if (w.isBlank() || r.isBlank() || w == r) return false
        val key = key(prev, w, r)
        counts[key] = (counts[key] ?: 0) + 1
        trim()
        return true
    }

    /**
     * The reading to put first for a swipe after [prev] whose readings are [slate] (rank order),
     * or null to keep the engine's order. Only a remembered fix of the slate's TOP word to another
     * word IN the slate qualifies; with several, the most used wins.
     */
    /** A word fixed by hand, with no reliable previous word: applies after any word. */
    fun recordAnyContext(wrong: String, right: String): Boolean = record(ANY_PREV, wrong, right)

    fun preferred(prev: String, slate: List<String>): String? {
        val top = slate.firstOrNull()?.lowercase() ?: return null
        val p = prev.lowercase()
        var best: String? = null
        var bestCount = 0
        for (candidate in slate.drop(1)) {
            val c = (counts[key(p, top, candidate.lowercase())] ?: 0) +
                (counts[key(ANY_PREV, top, candidate.lowercase())] ?: 0)
            if (c == 0) continue
            if (c > bestCount) {
                best = candidate
                bestCount = c
            }
        }
        return best
    }

    /** Extra log-score for [word] after [prev] from accepted fixes (0 when none). */
    fun bonus(prev: String?, word: String): Double {
        val p = (prev ?: "").lowercase()
        val w = word.lowercase()
        var uses = 0
        val suffix = "|$w"
        val prefix = "$p|"
        val anyPrefix = "$ANY_PREV|"
        for ((k, c) in counts) if ((k.startsWith(prefix) || k.startsWith(anyPrefix)) && k.endsWith(suffix)) uses += c
        return minOf(uses * BONUS_NATS_PER_USE, MAX_BONUS_NATS)
    }

    /** [lm] with this memory's [bonus] added to every score. */
    fun boost(lm: WordContextLm): WordContextLm =
        if (counts.isEmpty()) lm else WordContextLm { prev, word -> lm.logProb(prev, word) + bonus(prev, word) }

    private fun trim() {
        if (counts.size <= MAX_ENTRIES) return
        val drop = counts.entries.sortedBy { it.value }.take(counts.size - MAX_ENTRIES).map { it.key }
        drop.forEach { counts.remove(it) }
    }

    private fun key(prev: String, wrong: String, right: String) = "${prev.lowercase()}|$wrong|$right"

    companion object {
        const val BONUS_NATS_PER_USE = 2.0
        const val MAX_BONUS_NATS = 6.0
        const val MAX_ENTRIES = 2000
        /** Previous-word slot for corrections learned without one ([recordAnyContext]). */
        const val ANY_PREV = "*"

        /** Parse saved entries (`prev|wrong|right=count` lines). */
        fun parse(lines: Collection<String>): Map<String, Int> {
            val out = LinkedHashMap<String, Int>()
            for (line in lines) {
                val eq = line.lastIndexOf('=')
                if (eq <= 0) continue
                val count = line.substring(eq + 1).toIntOrNull() ?: continue
                val key = line.substring(0, eq)
                if (key.count { it == '|' } != 2) continue
                out[key] = count
            }
            return out
        }

        /** Saved form of [entries]. */
        fun format(entries: Map<String, Int>): Set<String> = entries.map { (k, v) -> "$k=$v" }.toSet()
    }
}
