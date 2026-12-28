package tribixbite.cleverkeys

import android.content.Context
import android.util.Log

/**
 * RightSwipe: words only ever written with a capital (Brisbane, Monday, January), from the
 * Hunspell en_US dictionary (`assets/dictionaries/en_proper_nouns.txt`). The bundled word list
 * is all lower case (its frequency source casefolds), so without this a swiped "brisbane"
 * would stay lower case. AOSP LatinIME's main dictionary keeps such words capitalised the same
 * way. Words that are also ordinary lower-case words (may/May, march/March) are not in the
 * list: the context decides those.
 */
object ProperNouns {
    private const val ASSET = "dictionaries/en_proper_nouns.txt"
    @Volatile private var byLower: Map<String, String> = emptyMap()
    @Volatile private var loading = false

    fun load(context: Context) {
        if (byLower.isNotEmpty() || loading) return
        loading = true
        val app = context.applicationContext ?: context
        Thread {
            try {
                val map = HashMap<String, String>(20000)
                app.assets.open(ASSET).bufferedReader().useLines { lines ->
                    lines.forEach { w ->
                        val t = w.trim()
                        if (t.isNotEmpty() && !t.startsWith("#")) map[t.lowercase()] = t
                    }
                }
                byLower = map
            } catch (e: Exception) {
                Log.w("ProperNouns", "Loading the proper-noun list failed", e)
            } finally {
                loading = false
            }
        }.start()
    }

    /** [word] with its capital when it is a proper noun written all in lower case; else unchanged. */
    fun cased(word: String): String {
        if (word.isEmpty() || word.any { it.isUpperCase() }) return word
        return byLower[word] ?: word
    }
}
