package tribixbite.cleverkeys.sentencefix

/**
 * RightSwipe: which words were changed into other words between two readings of a text box.
 * Words are aligned by their longest common subsequence; a stretch where both sides differ by
 * the same number of words (one or two), with matching words on both sides of it, is a
 * replacement. Insertions, deletions and stretches at the edges of the window are not. Case
 * and surrounding punctuation are ignored.
 */
object RsEditDiff {
    private fun core(w: String) = w.trim { !it.isLetterOrDigit() && it != '\'' && it != '\u2019' }
    private fun isWord(w: String) = w.isNotEmpty() && w.all { it.isLetter() || it == '\'' || it == '\u2019' }

    /** (word before, old word, new word) for each replacement. */
    fun replacedWords(was: List<String>, now: List<String>): List<Triple<String, String, String>> {
        val a = was.map { core(it).lowercase() }
        val b = now.map { core(it).lowercase() }
        if (a.size > 300 || b.size > 300) return emptyList()
        val lcs = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in a.indices.reversed()) for (j in b.indices.reversed()) {
            lcs[i][j] = if (a[i] == b[j]) lcs[i + 1][j + 1] + 1 else maxOf(lcs[i + 1][j], lcs[i][j + 1])
        }
        // Matched index pairs in order.
        val pairs = ArrayList<Pair<Int, Int>>()
        var i = 0; var j = 0
        while (i < a.size && j < b.size) {
            when {
                a[i] == b[j] -> { pairs.add(i to j); i++; j++ }
                lcs[i + 1][j] >= lcs[i][j + 1] -> i++
                else -> j++
            }
        }
        val out = ArrayList<Triple<String, String, String>>()
        for (k in 0 until pairs.size - 1) {
            val (ai, bj) = pairs[k]
            val (ai2, bj2) = pairs[k + 1]
            val olds = ((ai + 1) until ai2).map { core(was[it]) }
            val news = ((bj + 1) until bj2).map { core(now[it]) }
            if (olds.isEmpty() || olds.size != news.size || olds.size > 2) continue
            for (n in olds.indices) {
                val o = olds[n]; val w = news[n]
                if (!isWord(o) || !isWord(w) || o.equals(w, ignoreCase = true)) continue
                val prev = if (n == 0) core(now[bj]) else news[n - 1]
                out.add(Triple(prev, o, w))
            }
        }
        return out
    }
}
