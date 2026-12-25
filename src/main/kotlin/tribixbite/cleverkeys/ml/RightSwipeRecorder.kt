package tribixbite.cleverkeys.ml

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * RightSwipe test recording. While the "Record swipes" switch is on, every swiped word is
 * appended as one JSON line: the touch trace and key boxes ([SwipeMLData.toJSON]), the word
 * the keyboard committed, its other candidates, and the text before the cursor. The file is
 * replayed off the phone to test the decoder and the sentence fix. Never in password fields.
 */
object RightSwipeRecorder {
    const val PREF = "rightswipe_record_swipes"
    private const val DIR = "swipe_ml_export"
    private const val NAME = "rightswipe-recording.txt"

    fun file(context: Context): File? =
        context.getExternalFilesDir(null)?.let { File(File(it, DIR), NAME) }

    fun enabled(context: Context): Boolean = try {
        tribixbite.cleverkeys.DirectBootAwarePreferences.get_shared_preferences(context).getBoolean(PREF, false)
    } catch (_: Exception) {
        false
    }

    /** Swipes recorded so far. */
    fun count(context: Context): Int = try {
        file(context)?.takeIf { it.exists() }?.useLines { lines -> lines.count { it.isNotBlank() } } ?: 0
    } catch (_: Exception) {
        0
    }

    fun clear(context: Context) {
        try { file(context)?.delete() } catch (_: Exception) {}
    }

    fun record(
        context: Context,
        swipe: SwipeMLData?,
        committed: String,
        candidates: List<String>,
        textBefore: String?,
    ) {
        if (swipe == null || !enabled(context)) return
        try {
            val f = file(context) ?: return
            f.parentFile?.mkdirs()
            val line = JSONObject().apply {
                put("committed", committed)
                put("candidates", JSONArray(candidates))
                put("text_before", textBefore ?: JSONObject.NULL)
                put("time_ms", System.currentTimeMillis())
                put("swipe", swipe.copyWith(committed, "rightswipe_test").toJSON())
            }
            f.appendText(line.toString() + "\n")
        } catch (_: Exception) {
        }
    }
}
