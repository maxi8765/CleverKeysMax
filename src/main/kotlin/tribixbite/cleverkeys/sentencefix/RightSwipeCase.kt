package tribixbite.cleverkeys.sentencefix

/**
 * RightSwipe: words that are always written with a capital. "i" and its contractions (also
 * the apostrophe-less "il", "im", "ive"), the days of the week and the months that are never
 * ordinary words ("may" and "march" are left alone).
 */
object RightSwipeCase {
    private val FIXED = mapOf(
        "i" to "I", "i'm" to "I'm", "i'll" to "I'll", "i'd" to "I'd", "i've" to "I've",
        "il" to "I'll", "im" to "I'm", "ive" to "I've",
        "monday" to "Monday", "tuesday" to "Tuesday", "wednesday" to "Wednesday",
        "thursday" to "Thursday", "friday" to "Friday", "saturday" to "Saturday",
        "sunday" to "Sunday",
        "january" to "January", "february" to "February", "april" to "April",
        "june" to "June", "july" to "July", "august" to "August", "september" to "September",
        "october" to "October", "november" to "November", "december" to "December",
    )

    /** The always-capitalised form of [word] (curly apostrophes kept), or null if it has none. */
    fun fixed(word: String): String? {
        if (word.isEmpty() || !word[0].isLowerCase()) return null
        val curly = '\u2019' in word
        val key = word.replace('\u2019', '\'')
        val out = FIXED[key] ?: return null
        return if (curly) out.replace('\'', '\u2019') else out
    }

    /** [word] with its fixed capital form applied, or unchanged. */
    fun apply(word: String): String = fixed(word) ?: word
}
