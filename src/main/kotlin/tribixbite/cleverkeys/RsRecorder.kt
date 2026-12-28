package tribixbite.cleverkeys

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * RightSwipe "Record swipes for testing" (spec, Settings): while on, every swipe and every
 * correction is appended as one JSON line to `files/rs_recording/rightswipe-recording.txt`,
 * for replay off the phone. Settings sends or deletes the file.
 *
 * A swipe line holds the chosen word, the scored candidates (C, G, B), the previous word, the
 * trace and letter centres in keyboard-view pixels, the key width, the corner threshold and
 * the offsets. A correction line holds the previous word, the wrong word and the right word.
 */
object RsRecorder {
    const val PREF = "rs_record_swipes"
    private const val DIR = "rs_recording"
    private const val NAME = "rightswipe-recording.txt"

    fun file(context: Context): File = File(File(context.filesDir, DIR).apply { mkdirs() }, NAME)

    fun enabled(context: Context): Boolean = try {
        DirectBootAwarePreferences.get_shared_preferences(context).getBoolean(PREF, false)
    } catch (_: Exception) { false }

    fun count(context: Context): Int = try {
        val f = file(context); if (f.exists()) f.useLines { it.count() } else 0
    } catch (_: Exception) { 0 }

    fun delete(context: Context) { try { file(context).delete() } catch (_: Exception) {} }

    private fun append(context: Context, o: JSONObject) {
        try {
            o.put("time_ms", System.currentTimeMillis())
            file(context).appendText(o.toString() + "\n")
        } catch (e: Exception) {
            Log.w("RsRecorder", "Recording failed", e)
        }
    }

    fun swipe(
        context: Context, prev: String, ranked: List<RsWordChooser.Scored>, ev: RsWordChooser.SwipeEvidence,
        textBefore: String? = null, anchor: String? = null, lastSwiped: String? = null,
    ) {
        if (!enabled(context)) return
        val o = JSONObject()
        o.put("type", "swipe")
        o.put("prev", prev)
        // For checking correction capture: the text before this swipe, and the spot and word of
        // the previous swipe it is compared with.
        o.put("text_before", textBefore ?: JSONObject.NULL)
        o.put("last_anchor", anchor ?: JSONObject.NULL)
        o.put("last_swiped", lastSwiped ?: JSONObject.NULL)
        o.put("chosen", ranked.firstOrNull()?.word ?: "")
        o.put("candidates", JSONArray().apply {
            for (s in ranked.take(15)) put(JSONObject().put("w", s.word).put("c", s.context).put("g", s.geometry).put("b", s.bonus).put("t", s.total))
        })
        o.put("trace", JSONArray().apply { for (p in ev.trace) put(JSONArray().put(p.x).put(p.y)) })
        o.put("keys", JSONObject().apply { for ((c, p) in ev.centres) put(c.toString(), JSONArray().put(p.x).put(p.y)) })
        o.put("key_width", ev.keyWidth)
        o.put("turn_deg", ev.turnDeg)
        o.put("vertical_offset", RsOffsets.vertical.toDouble())
        o.put("horizontal_offset", RsOffsets.horizontal.toDouble())
        append(context, o)
    }

    /** A note for checking capture (a sent box, a typed-over word). */
    fun event(context: Context, kind: String, detail: String) {
        if (!enabled(context)) return
        append(context, JSONObject().put("type", kind).put("detail", detail))
    }

    fun correction(context: Context, prev: String, wrong: String, right: String) {
        if (!enabled(context)) return
        append(context, JSONObject().put("type", "correction").put("prev", prev).put("wrong", wrong).put("right", right))
    }
}
