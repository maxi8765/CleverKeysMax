package tribixbite.cleverkeys

/**
 * RightSwipe "word edited anywhere in the text" (spec, What counts as a correction): the words
 * around the cursor at the last keyboard action are compared with the words now, by longest
 * common subsequence. A change that swaps one or two words for the same number of new words,
 * with unchanged words on both sides, is a correction of each word. Pure JVM.
 */
object RsEditDiff {
    data class Change(val prev: String, val wrong: String, val right: String)

    private val WORD = Regex("[\\p{L}\\p{N}'’]+")

    fun words(text: String): List<String> = WORD.findAll(text).map { it.value }.toList()

    fun changes(old: List<String>, new: List<String>): List<Change> {
        val n = old.size; val m = new.size
        if (n == 0 || m == 0 || n > 400 || m > 400) return emptyList()
        val l = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) for (j in m - 1 downTo 0) {
            l[i][j] = if (old[i] == new[j]) l[i + 1][j + 1] + 1 else maxOf(l[i + 1][j], l[i][j + 1])
        }
        // Walk the alignment, collecting the unmatched runs between matches.
        val out = ArrayList<Change>()
        var i = 0; var j = 0
        var lastMatched = false
        while (i < n && j < m) {
            if (old[i] == new[j]) { i++; j++; lastMatched = true; continue }
            val si = i; val sj = j
            while (i < n && j < m && old[i] != new[j]) {
                if (l[i + 1][j] >= l[i][j + 1]) i++ else j++
            }
            val removed = old.subList(si, i); val added = new.subList(sj, j)
            // Unchanged words on both sides: not at the edge of either window.
            val inside = lastMatched && i < n && j < m
            if (inside && removed.size == added.size && removed.size in 1..2) {
                for (k in removed.indices) {
                    val prev = if (sj + k > 0) new[sj + k - 1] else ""
                    if (!removed[k].equals(added[k], ignoreCase = true)) out.add(Change(prev.lowercase(), removed[k], added[k]))
                }
            }
        }
        return out
    }
}
