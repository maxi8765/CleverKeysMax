package tribixbite.cleverkeys

import android.content.Context
import android.util.Log

/**
 * RightSwipe: words only ever written with a capital (Brisbane, Monday, January), from the
 * Hunspell en_US dictionary. The bundled word list is all lower case (its frequency source
 * casefolds), so without this a swiped "brisbane" stays lower case. AOSP LatinIME keeps such
 * words capitalised in its main dictionary in the same way.
 */
object ProperNouns {
    private const val ASSET = "dictionaries/en_proper_nouns.txt"
    @Volatile private var byLower: Map<String, String> = emptyMap()

    fun load(context: Context) {
        if (byLower.isNotEmpty()) return
        Thread {
            try {
                val map = HashMap<String, String>(16384)
                context.assets.open(ASSET).bufferedReader().useLines { lines ->
                    lines.forEach { w -> if (w.isNotBlank() && !w.startsWith("#")) map[w.lowercase()] = w.trim() }
                }
                byLower = map
            } catch (e: Exception) {
                Log.w("ProperNouns", "Loading the proper-noun list failed", e)
            }
        }.start()
    }

    /** [word] with its capital when it is a proper noun written in lower case; otherwise unchanged. */
    fun cased(word: String): String {
        if (word.isEmpty() || !word[0].isLowerCase()) return word
        return byLower[word] ?: word
    }
}
