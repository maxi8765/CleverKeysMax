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

    /**
     * RightSwipe: where the user is typing, as "app" and "app#mode" (mode = the kind of text
     * box: chat, email, subject, search, address, text). A correction is kept for the mode, the
     * app and everywhere; a lookup uses the narrowest of those that has learned anything.
     */
    @Volatile var app: String? = null
    @Volatile var mode: String? = null
    private fun scopes(): List<String> = listOfNotNull(
        app?.let { a -> mode?.let { "$a#$it" } }, app,
    )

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
        for (k in listOf(key(prev, w, r)) + scopes().map { "$it@" + key(prev, w, r) }) {
            counts[k] = (counts[k] ?: 0) + 1
        }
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
        // Narrowest scope that learned anything about this swipe decides (this app in this
        // mode, this app, then everywhere).
        val scope = (scopes().map { "$it@" } + "").firstOrNull { sc ->
            slate.drop(1).any { c ->
                (counts["$sc" + key(p, top, c.lowercase())] ?: 0) + (counts["$sc" + key(ANY_PREV, top, c.lowercase())] ?: 0) > 0
            }
        } ?: return null
        for (candidate in slate.drop(1)) {
            val c = (counts[scope + key(p, top, candidate.lowercase())] ?: 0) +
                (counts[scope + key(ANY_PREV, top, candidate.lowercase())] ?: 0)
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
        // Narrowest scope with any learning wins: this app in this mode, then this app, then
        // every app (unscoped keys).
        // A scope that learned anything about this word after this word (as the wrong or the
        // right one) decides alone, so Gmail's "to date" is not undone by WhatsApp's "to Tara".
        for (scope in scopes().map { "$it@" } + "") {
            if (!touches(scope, p, w)) continue
            return minOf(usesIn(scope, p, w) * BONUS_NATS_PER_USE, MAX_BONUS_NATS)
        }
        return 0.0
    }

    private fun touches(scope: String, p: String, w: String): Boolean {
        val prefixes = listOf("$scope$p|", "$scope$ANY_PREV|")
        for (k in counts.keys) {
            if (prefixes.none { k.startsWith(it) }) continue
            if (scope.isEmpty() && '@' in k.substringBefore('|')) continue
            val parts = k.split('|')
            if (parts.size == 3 && (parts[1] == w || parts[2] == w)) return true
        }
        return false
    }

    private fun usesIn(scope: String, p: String, w: String): Int {
        var uses = 0
        val suffix = "|$w"
        val prefix = "$scope$p|"
        val anyPrefix = "$scope$ANY_PREV|"
        for ((k, c) in counts) {
            if (!(k.startsWith(prefix) || k.startsWith(anyPrefix)) || !k.endsWith(suffix)) continue
            if (scope.isEmpty() && '@' in k.substringBefore('|')) continue
            uses += c
        }
        return uses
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
        const val BONUS_NATS_PER_USE = 1.0
        const val MAX_BONUS_NATS = 3.0
        const val MAX_ENTRIES = 6000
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
