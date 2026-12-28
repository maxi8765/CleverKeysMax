package tribixbite.cleverkeys

import android.content.Context
import android.text.InputType
import android.util.Log
import android.view.inputmethod.EditorInfo
import org.json.JSONObject
import java.io.File

/**
 * RightSwipe runtime state for the word choice (spec: Dictionary and Learning, plan 28 Dec 2026):
 *
 * - the last swipe's evidence ([lastEvidence]) and the keyboard's letter centres ([centres]);
 * - the context score C(w) ([contextModel]);
 * - the learning bonus B(w) = B_corr + B_swipe, each up to [BONUS_CAP] nats, from
 *   corrections (previous word, wrong word, right word) and remembered swipes (previous word,
 *   corner-key sequence, final word), kept per app + box kind, per app and for all apps; the
 *   narrowest scope with a record decides;
 * - the recent taps, for the tap touch-position bias;
 * - the last few word choices, for the Settings status line.
 *
 * Learning is stored in `files/rs_learning.json`, at most [MAX_ENTRIES] entries per table.
 */
object RsSwipeMemory {
    private const val TAG = "RsSwipeMemory"
    const val BONUS_CAP = 3.0
    /** Settings reads the last five word choices from this preference. */
    const val STATUS_PREF = "rs_status_recent"
    const val NGRAM_CANDIDATES = 40
    private const val MAX_ENTRIES = 6000
    private const val FILE = "rs_learning.json"

    @Volatile var lastEvidence: RsWordChooser.SwipeEvidence? = null

    // ── keyboard letter centres (for taps) ──────────────────────────────────────

    @Volatile var centres: Map<Char, RsWordChooser.P> = emptyMap()
        private set
    @Volatile var keyWidth: Double = 0.0
        private set

    fun setCentres(c: Map<Char, RsWordChooser.P>, kw: Double) {
        if (c.size >= 26 && kw > 0) { centres = c; keyWidth = kw }
    }

    // ── recent taps ─────────────────────────────────────────────────────────────

    private val taps = ArrayDeque<RsWordChooser.Tap>()

    @Synchronized fun noteTap(letter: Char, x: Float, y: Float) {
        taps.addLast(RsWordChooser.Tap(letter, RsWordChooser.P(x.toDouble(), y.toDouble())))
        while (taps.size > 64) taps.removeFirst()
    }

    @Synchronized fun noteTapDeleted() { taps.removeLastOrNull() }

    /** The taps that typed [word] (its last letters, in order), or plain letters when unknown. */
    @Synchronized fun tapsFor(word: String): List<RsWordChooser.Tap> {
        val lower = word.lowercase()
        if (taps.size >= lower.length) {
            val tail = taps.toList().takeLast(lower.length)
            if (tail.map { it.letter.lowercaseChar() }.joinToString("") == lower) return tail
        }
        return lower.map { RsWordChooser.Tap(it, null) }
    }

    // ── scope ───────────────────────────────────────────────────────────────────

    @Volatile private var scopes: List<String> = listOf("*")

    /** The box kind of [info]: chat, message, subject, address, search, long text, text. */
    fun boxKind(info: EditorInfo?): String {
        if (info == null) return "text"
        val type = info.inputType
        val variation = type and InputType.TYPE_MASK_VARIATION
        val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
        return when {
            action == EditorInfo.IME_ACTION_SEARCH -> "search"
            variation == InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE -> "chat"
            variation == InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE -> "message"
            variation == InputType.TYPE_TEXT_VARIATION_EMAIL_SUBJECT -> "subject"
            variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_URI -> "address"
            (type and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0 -> "long text"
            else -> "text"
        }
    }

    /** The editor the keyboard is typing in now. */
    @Volatile var editorInfo: EditorInfo? = null
        private set

    fun setScope(info: EditorInfo?) {
        editorInfo = info
        val app = info?.packageName ?: ""
        scopes = if (app.isEmpty()) listOf("*") else listOf("$app#${boxKind(info)}", app, "*")
    }

    // ── learning store ──────────────────────────────────────────────────────────

    /** "scope\tprev\twrong\tright" → count. */
    private val corrections = LinkedHashMap<String, Int>()
    /** "scope\tprev\tsignature" → (final word → count). */
    private val swipes = LinkedHashMap<String, MutableMap<String, Int>>()
    private var loaded = false
    private var dirty = false

    @Synchronized private fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        try {
            val f = File(context.filesDir, FILE)
            if (!f.exists()) return
            val o = JSONObject(f.readText())
            o.optJSONObject("corrections")?.let { c -> c.keys().forEach { k -> corrections[k] = c.getInt(k) } }
            o.optJSONObject("swipes")?.let { s ->
                s.keys().forEach { k ->
                    val m = s.getJSONObject(k); val words = LinkedHashMap<String, Int>()
                    m.keys().forEach { w -> words[w] = m.getInt(w) }
                    swipes[k] = words
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Reading learned data failed", e)
        }
    }

    @Synchronized fun save(context: Context) {
        if (!dirty) return
        try {
            while (corrections.size > MAX_ENTRIES) corrections.remove(corrections.keys.first())
            while (swipes.size > MAX_ENTRIES) swipes.remove(swipes.keys.first())
            val o = JSONObject()
            o.put("corrections", JSONObject(corrections as Map<*, *>))
            val s = JSONObject()
            for ((k, m) in swipes) s.put(k, JSONObject(m as Map<*, *>))
            o.put("swipes", s)
            val f = File(context.filesDir, FILE)
            val tmp = File(context.filesDir, "$FILE.tmp")
            tmp.writeText(o.toString())
            tmp.renameTo(f)
            dirty = false
        } catch (e: Exception) {
            Log.w(TAG, "Saving learned data failed", e)
        }
    }

    private fun key(vararg parts: String) = parts.joinToString("\t")

    /** Learn: after [prev], the user changed [wrong] into [right] (every scope). */
    @Synchronized fun recordCorrection(context: Context, prev: String, wrong: String, right: String) {
        ensureLoaded(context)
        val w = wrong.lowercase(); val r = right.lowercase()
        if (w == r || r.isEmpty()) return
        RsRecorder.correction(context, prev, w, r)
        for (s in scopes) {
            val k = key(s, prev, w, r)
            corrections[k] = (corrections.remove(k) ?: 0) + 1
        }
        dirty = true
        // A remembered swipe that ended as [wrong] really ended as [right].
        pending.lastOrNull { it.word.equals(wrong, ignoreCase = true) }?.word = r
        save(context)
    }

    private class PendingSwipe(val prev: String, val signature: String, var word: String, val scopes: List<String>)
    private val pending = ArrayList<PendingSwipe>()

    /** Remember a committed swipe until the text is sent ([flush]). */
    @Synchronized private fun notePendingSwipe(prev: String, signature: String, word: String) {
        if (signature.isEmpty()) return
        pending.add(PendingSwipe(prev, signature, word.lowercase(), scopes))
        while (pending.size > 200) pending.removeAt(0)
    }

    /** The text was sent or the box left: remembered swipes are saved against their final words. */
    @Synchronized fun flush(context: Context) {
        ensureLoaded(context)
        for (p in pending) for (s in p.scopes) {
            val k = key(s, p.prev, p.signature)
            val m = swipes.remove(k) ?: LinkedHashMap()
            m[p.word] = (m[p.word] ?: 0) + 1
            swipes[k] = m
            dirty = true
        }
        pending.clear()
        save(context)
    }

    /** A swipe's signature: the letters its corners landed on, repeats collapsed. */
    fun signature(ev: RsWordChooser.SwipeEvidence): String {
        val sb = StringBuilder()
        for (c in ev.corners) {
            var best = ' '; var bd = Double.MAX_VALUE
            for ((ch, p) in ev.centres) {
                val d = Math.hypot(p.x - c.x, p.y - c.y)
                if (d < bd) { bd = d; best = ch }
            }
            if (sb.isEmpty() || sb.last() != best) sb.append(best)
        }
        return sb.toString()
    }

    /**
     * B(w) = B_corr + B_swipe in nats. B_corr: corrections into [word] from any of [candidates]
     * after [prev]; B_swipe: earlier swipes with [signature] after [prev] that ended as [word].
     * The narrowest scope with a record decides each part.
     */
    @Synchronized fun bonus(context: Context, prev: String, word: String, candidates: Collection<String>, signature: String?): Double {
        ensureLoaded(context)
        val w = word.lowercase()
        var bc = 0.0
        for (s in scopes) {
            var touched = false; var n = 0
            for (x in candidates) {
                val xl = x.lowercase()
                if (xl == w) continue
                corrections[key(s, prev, xl, w)]?.let { n += it; touched = true }
                if (!touched && corrections.keys.any { it.startsWith(key(s, prev, xl) + "\t") }) touched = true
            }
            if (touched) { bc = minOf(n.toDouble(), BONUS_CAP); break }
        }
        var bs = 0.0
        if (!signature.isNullOrEmpty()) {
            for (s in scopes) {
                val m = swipes[key(s, prev, signature)] ?: continue
                bs = minOf((m[w] ?: 0).toDouble(), BONUS_CAP); break
            }
        }
        return bc + bs
    }

    // ── context C(w) ────────────────────────────────────────────────────────────

    class ContextModel(private val lm: StaticContextLm?, private val isLearnedWord: (String) -> Boolean) {
        /** A mid-ranked word's frequency, for learned words the model does not name. */
        private val midRank: Double by lazy {
            val m = lm ?: return@lazy RsWordChooser.CONTEXT_FLOOR
            val all = ArrayList<Float>()
            m.forEachWord { _, u -> if (u > 0f) all.add(u) }
            if (all.isEmpty()) RsWordChooser.CONTEXT_FLOOR else { all.sort(); all[all.size / 2].toDouble() }
        }

        fun nextWords(prev: String, k: Int): List<String> {
            val m = lm ?: return emptyList()
            if (prev.isEmpty()) return emptyList()
            return try { m.top(prev, k).map { it.word } } catch (_: Exception) { emptyList() }
        }

        /** C(w) in nats. */
        fun score(prev: String, word: String): Double {
            val m = lm ?: return 0.0
            val w = word.lowercase()
            if (!m.contains(w)) {
                return RsWordChooser.context(if (isLearnedWord(word)) midRank else 0.0)
            }
            val p = if (prev.isEmpty() || !m.hasContext(prev)) m.unigram(w).toDouble()
                else m.probability(prev, w).toDouble()
            return RsWordChooser.context(p)
        }
    }

    @Volatile var learnedWordCheck: (String) -> Boolean = { false }

    @Volatile private var cachedModel: Pair<StaticContextLm?, ContextModel>? = null

    fun contextModel(context: Context): ContextModel {
        val lm = try { BigramModel.getInstance(context).staticLmFor("en") } catch (_: Exception) { null }
        cachedModel?.let { (l, m) -> if (l === lm) return m }
        val m = ContextModel(lm) { learnedWordCheck(it) }
        cachedModel = lm to m
        return m
    }

    // ── status: the last word choices ───────────────────────────────────────────

    private val recent = ArrayDeque<String>()

    @Synchronized fun noteChoice(context: Context, kind: String, prev: String, ranked: List<RsWordChooser.Scored>, ev: RsWordChooser.SwipeEvidence? = null) {
        val win = ranked.firstOrNull() ?: return
        val run = ranked.getOrNull(1)
        fun f(s: RsWordChooser.Scored) = "%s (C %.1f, G %.1f, B %.1f)".format(java.util.Locale.ROOT, s.word, s.context, s.geometry, s.bonus)
        val line = "$kind: " + f(win) + (run?.let { " over " + f(it) } ?: "")
        recent.addFirst(line)
        while (recent.size > 5) recent.removeLast()
        try {
            DirectBootAwarePreferences.get_shared_preferences(context).edit()
                .putString(STATUS_PREF, recent.joinToString("\n")).apply()
        } catch (_: Exception) {}
        if (ev != null) notePendingSwipe(prev, signature(ev), win.word)
    }

    /** The committed swipe ended as another word before any correction was recorded. */
    @Synchronized fun replacePendingWord(old: String, new: String) {
        pending.lastOrNull { it.word.equals(old, ignoreCase = true) }?.word = new.lowercase()
    }

    @Synchronized fun recentChoices(): List<String> = recent.toList()
}
