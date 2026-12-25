package tribixbite.cleverkeys.sentencefix

import android.content.Context

/**
 * RightSwipe: an optional proofreader outside the keyboard's own models. Only the private
 * "RightSwipe Nano" test build supplies one (Google's Gemini Nano through ML Kit); the
 * standard build has none and never links Google's library.
 */
interface ExternalProofreader {
    /** A short name for the status line. */
    val name: String

    /** Blocking (background thread): the proofread text, or null if unavailable or unchanged. */
    fun proofread(text: String): String?

    /** Why it is unavailable, for the status line, or null when ready. */
    fun problem(): String?

    /** Blocking (background thread): checks the model now and returns a short status line. */
    fun availability(): String = problem() ?: "ready"

    companion object {
        private const val NANO_CLASS = "tribixbite.cleverkeys.nano.NanoProofreader"

        /** The test build's proofreader, or null in the standard build. */
        fun load(context: Context): ExternalProofreader? = try {
            Class.forName(NANO_CLASS).getConstructor(Context::class.java).newInstance(context) as ExternalProofreader
        } catch (e: ClassNotFoundException) {
            null
        } catch (e: Throwable) {
            null
        }
    }
}
