package tribixbite.cleverkeys

import android.content.Context

/**
 * RightSwipe rebuild: one clean start for everything the keyboard has learned. On the first run
 * of the rebuilt keyboard it removes My words (every language's custom word list and swipe
 * priorities), the correction memory and the swipe-correction counts, so no half-learned entry
 * from earlier builds (such as "indooroopill") survives. Runs once; later builds keep what is
 * learned from then on.
 */
object RightSwipeFreshStart {
    private const val FLAG = "rs_fresh_start_v1"

    fun runOnce(context: Context) {
        try {
            val prefs = DirectBootAwarePreferences.get_shared_preferences(context)
            if (prefs.getBoolean(FLAG, false)) return
            val edit = prefs.edit()
            for (key in prefs.all.keys) {
                if (key == "custom_words" || key.startsWith("custom_words_") || key.startsWith("swipe_priority_")) {
                    edit.remove(key)
                }
            }
            edit.putBoolean(FLAG, true).apply()
            context.getSharedPreferences("sentence_fix_memory", Context.MODE_PRIVATE).edit().clear().apply()
            SwipeCorrectionStore.getInstance(context).clearAll()
        } catch (_: Exception) {
        }
    }
}
