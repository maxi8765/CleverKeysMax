package tribixbite.cleverkeys.sentencefix

/**
 * Reading the current sentence out of the editor text before the cursor, matching it to the
 * swipes that wrote it, and planning the edit that applies a repair. Pure JVM.
 *
 * The keyboard does not keep its own copy of the sentence: typed words, pastes, cursor moves and
 * other apps all change the field. So the sentence is always read back from the editor, and the
 * only thing remembered is the list of recent swipe auto-inserts ([SwipedWord]). Each editor word
 * is matched to a swipe by walking both lists from the end; a word that does not match the next
 * swipe is treated as typed (never changed). A mismatch therefore costs a repair, never a wrong
 * edit.
 */
object SentenceText {

    /** A word in the editor text, with its [start] and exclusive [end] offsets. */
    data class EditorWord(val text: String, val start: Int, val end: Int)

    /** One swipe auto-insert as remembered: the committed word and the slate it came from. */
    data class SwipedWord(
        val word: String,
        val candidates: List<String>,
        val scores: List<Int>,
        val shape: Any? = null,
    )

    /** The current sentence as tokens, with the editor words they came from (same order). */
    data class Sentence(val tokens: List<SentenceToken>, val words: List<EditorWord>)

    /** The edit applying a repair: delete [deleteBeforeCursor] chars, then insert [insert]. */
    data class Edit(val deleteBeforeCursor: Int, val insert: String)

    private const val SENTENCE_END = ".!?\n"

    /** Letters, digits and the in-word joiners. */
    fun isWordChar(c: Char): Boolean = c.isLetterOrDigit() || c == '\'' || c == '’' || c == '-'

    /**
     * The words of the sentence the cursor is in: everything after the last sentence end
     * (`.`, `!`, `?`, newline) in [textBeforeCursor]. Trailing spaces are ignored; text ending in
     * a sentence end has an empty current sentence.
     */
    fun currentSentenceWords(textBeforeCursor: String): List<EditorWord> {
        var start = textBeforeCursor.length
        while (start > 0 && textBeforeCursor[start - 1] !in SENTENCE_END) start--
        val words = ArrayList<EditorWord>()
        var i = start
        while (i < textBeforeCursor.length) {
            if (isWordChar(textBeforeCursor[i])) {
                val s = i
                while (i < textBeforeCursor.length && isWordChar(textBeforeCursor[i])) i++
                words.add(EditorWord(textBeforeCursor.substring(s, i), s, i))
            } else {
                i++
            }
        }
        return words
    }

    /**
     * How many unmatched swipes the matcher may skip to find an editor word's swipe: a swipe
     * whose word the user since edited or deleted no longer appears, and must not block the
     * swipes before it from matching.
     */
    private const val MAX_SKIPPED_SWIPES = 2

    /**
     * The current sentence as [SentenceToken]s. [swipes] are the recent swipe auto-inserts,
     * oldest first. Matching walks back from the newest word: an editor word equal (exactly,
     * case included) to one of the next [MAX_SKIPPED_SWIPES] + 1 unmatched swipes' words is that
     * swipe, and the swipes skipped over are dropped; anything else is typed.
     */
    fun assemble(textBeforeCursor: String, swipes: List<SwipedWord>): Sentence {
        val words = currentSentenceWords(textBeforeCursor)
        val match = matchSwipes(words, swipes)
        val tokens = words.mapIndexed { w, word ->
            val m = match[w]
            if (m >= 0) SentenceToken.Swiped(word.text, swipes[m].candidates, swipes[m].scores, swipes[m].shape)
            else SentenceToken.Typed(word.text)
        }
        return Sentence(tokens, words)
    }

    /** For each of [words], the index of its swipe in [swipes], or -1 when it was typed. */
    fun matchSwipes(words: List<EditorWord>, swipes: List<SwipedWord>): IntArray {
        val out = IntArray(words.size) { -1 }
        var s = swipes.size - 1
        for (w in words.indices.reversed()) {
            val m = (s downTo maxOf(0, s - MAX_SKIPPED_SWIPES)).firstOrNull { swipes[it].word == words[w].text }
            if (m != null) { out[w] = m; s = m - 1 }
        }
        return out
    }

    /**
     * RightSwipe: [swipes] after [repair] was written into the text. A changed word's swipe now
     * reads as the new word, with the old word kept among its candidates, so a later check (more
     * of the sentence typed) can still put the old word back. Null when the words no longer match.
     */
    fun afterRepair(words: List<EditorWord>, swipes: List<SwipedWord>, repair: SentenceRepairResult): List<SwipedWord>? {
        if (words.size != repair.original.size) return null
        val match = matchSwipes(words, swipes)
        val out = swipes.toMutableList()
        for (i in repair.changedIndices) {
            val m = match[i]
            if (m < 0) continue
            val old = out[m]
            val new = repair.repaired[i]
            val cands = ArrayList<String>()
            val scores = ArrayList<Int>()
            fun add(w: String, sc: Int) {
                if (cands.none { it.equals(w, ignoreCase = true) }) { cands.add(w); scores.add(sc) }
            }
            fun scoreOf(w: String) = old.candidates.indexOfFirst { it.equals(w, ignoreCase = true) }
                .let { if (it >= 0) old.scores.getOrElse(it) { 1 } else 1 }
            add(new, scoreOf(new)); add(old.word, scoreOf(old.word))
            for ((k, c) in old.candidates.withIndex()) add(c, old.scores.getOrElse(k) { 1 })
            out[m] = old.copy(word = new, candidates = cands, scores = scores)
        }
        return out
    }

    /**
     * Plan the edit that turns the editor's sentence into [repair]'s. Returns null when the
     * editor no longer shows [repair]'s original words at [words]' offsets in [textBeforeCursor]
     * (the user edited, moved the cursor or the field changed). The edit rewrites the text from
     * the first changed word to the cursor, keeping everything between words untouched.
     */
    /**
     * RightSwipe: [words] (read from [readText]) placed in [now], the text before the cursor as
     * it is when the fix is ready. More words may have been typed after them, and a long text's
     * window may have slid; only the words themselves must be unchanged. Null when they are not
     * there any more.
     */
    fun realign(now: String, readText: String, words: List<EditorWord>): List<EditorWord>? {
        if (words.isEmpty()) return words
        fun fits(ws: List<EditorWord>) = ws.all { it.start >= 0 && it.end <= now.length && now.substring(it.start, it.end) == it.text }
        if (fits(words)) return words
        val first = words.first().start
        val span = readText.substring(first, words.last().end)
        val at = now.lastIndexOf(span)
        if (at < 0) return null
        val shift = at - first
        val moved = words.map { it.copy(start = it.start + shift, end = it.end + shift) }
        return moved.takeIf { fits(it) }
    }

    fun planEdit(textBeforeCursor: String, words: List<EditorWord>, repair: SentenceRepairResult): Edit? {
        if (words.size != repair.original.size || repair.changedIndices.isEmpty()) return null
        for ((i, w) in words.withIndex()) {
            if (w.end > textBeforeCursor.length) return null
            if (textBeforeCursor.substring(w.start, w.end) != w.text || w.text != repair.original[i]) return null
        }
        val first = repair.changedIndices.first()
        val from = words[first].start
        val out = StringBuilder()
        var at = from
        for (i in first until words.size) {
            val w = words[i]
            out.append(textBeforeCursor, at, w.start)
            out.append(repair.repaired[i])
            at = w.end
        }
        out.append(textBeforeCursor, at, textBeforeCursor.length)
        return Edit(textBeforeCursor.length - from, out.toString())
    }
}
