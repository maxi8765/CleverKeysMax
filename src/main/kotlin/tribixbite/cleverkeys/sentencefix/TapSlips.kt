package tribixbite.cleverkeys.sentencefix

/**
 * RightSwipe: real words one tapping slip away from a typed word, with a cost in nats (lower is
 * likelier). Slips: a neighbouring key hit instead (2.0), two letters swapped (2.5), a letter
 * doubled or an extra neighbouring key hit (2.5), any other extra letter (3.5), a letter missed
 * (3.0). Neighbours follow the QWERTY layout, rows offset as on the keyboard.
 */
object TapSlips {
    private val rows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    private val offset = listOf(0.0, 0.5, 1.5)

    private val neighbours: Map<Char, Set<Char>> by lazy {
        val pos = HashMap<Char, Pair<Double, Int>>()
        rows.forEachIndexed { r, row -> row.forEachIndexed { c, ch -> pos[ch] = (c + offset[r]) to r } }
        pos.mapValues { (ch, p) ->
            pos.filter { (o, q) -> o != ch && kotlin.math.abs(q.second - p.second) <= 1 && kotlin.math.abs(q.first - p.first) <= 1.01 }
                .keys.toSet()
        }
    }

    fun candidates(word: String, limit: Int = 12, isWord: (String) -> Boolean): List<Pair<String, Double>> {
        val best = HashMap<String, Double>()
        fun add(w: String, cost: Double) {
            if (w == word || w.isEmpty()) return
            if ((best[w] ?: Double.MAX_VALUE) <= cost) return
            if (!isWord(w)) return
            best[w] = cost
        }
        val n = word.length
        for (i in 0 until n) {
            val c = word[i]
            neighbours[c]?.forEach { add(word.substring(0, i) + it + word.substring(i + 1), 2.0) }
            if (i + 1 < n && word[i] != word[i + 1]) add(word.substring(0, i) + word[i + 1] + word[i] + word.substring(i + 2), 2.5)
            val extraCost = if ((i > 0 && (word[i - 1] == c || neighbours[word[i - 1]]?.contains(c) == true)) ||
                (i + 1 < n && (word[i + 1] == c || neighbours[word[i + 1]]?.contains(c) == true))) 2.5 else 3.5
            add(word.removeRange(i, i + 1), extraCost)
        }
        for (i in 0..n) for (ch in 'a'..'z') add(word.substring(0, i) + ch + word.substring(i), 3.0)
        return best.entries.sortedBy { it.value }.take(limit).map { it.key to it.value }
    }
}
