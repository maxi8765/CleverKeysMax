package tribixbite.cleverkeys

/** RightSwipe: pure text rules (no Android), so they can be unit tested. */
object RightSwipeText {
    private fun isSentenceEnd(c: Char) = c == '.' || c == '!' || c == '?' || c == '\n'

    /**
     * How many characters before the cursor make up the current sentence: everything after the
     * last sentence end, skipping the sentence's own trailing spaces and end marks first, so a
     * second hold deletes the sentence before.
     */
    fun sentenceDeleteCount(before: String): Int {
        var i = before.length
        // The sentence's own trailing spaces and end marks belong to it.
        while (i > 0 && (before[i - 1] == ' ' || isSentenceEnd(before[i - 1]))) i--
        while (i > 0 && !isSentenceEnd(before[i - 1])) i--
        // Keep the space after the previous sentence's end.
        while (i < before.length && before[i] == ' ' && i > 0) i++
        return before.length - i
    }

    /** Whether the last two characters before the cursor are a word's end and one space. */
    fun spaceToRemoveBefore(lastTwo: String): Boolean =
        lastTwo.length == 2 && lastTwo[1] == ' ' && (lastTwo[0].isLetterOrDigit() || lastTwo[0] in ")\"'’")
}
