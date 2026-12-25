package tribixbite.cleverkeys.nano

import android.content.Context
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.proofreading.Proofreader
import com.google.mlkit.genai.proofreading.ProofreaderOptions
import com.google.mlkit.genai.proofreading.Proofreading
import com.google.mlkit.genai.proofreading.ProofreadingRequest
import tribixbite.cleverkeys.sentencefix.ExternalProofreader
import java.util.concurrent.TimeUnit

/**
 * RightSwipe Nano test build only: Google's on-device Proofreading API (Gemini Nano in
 * Android's AICore service). Loaded by name from [ExternalProofreader.load]. Every call is
 * made from the keyboard's language-model thread and waits on its future there.
 */
class NanoProofreader(context: Context) : ExternalProofreader {
    override val name = "Gemini Nano"

    private val client: Proofreader = Proofreading.getClient(
        ProofreaderOptions.builder(context.applicationContext)
            .setInputType(ProofreaderOptions.InputType.KEYBOARD)
            .setLanguage(ProofreaderOptions.Language.ENGLISH)
            .build()
    )

    @Volatile private var lastProblem: String? = "not checked yet"

    private fun ready(): Boolean {
        val status = try {
            client.checkFeatureStatus().get(5, TimeUnit.SECONDS)
        } catch (e: Exception) {
            lastProblem = "status check failed (${e.javaClass.simpleName})"
            return false
        }
        return when (status) {
            FeatureStatus.AVAILABLE -> { lastProblem = null; true }
            FeatureStatus.DOWNLOADABLE -> {
                // The first request starts the download through AICore; report it meanwhile.
                lastProblem = "model downloadable (download starts on first use)"
                true
            }
            FeatureStatus.DOWNLOADING -> { lastProblem = "model downloading"; true }
            else -> { lastProblem = "not available on this phone"; false }
        }
    }

    override fun proofread(text: String): String? {
        if (!ready()) return null
        return try {
            val result = client.runInference(ProofreadingRequest.builder(text).build()).get(10, TimeUnit.SECONDS)
            val best = result.results.firstOrNull()?.text ?: return null
            lastProblem = null
            best.takeIf { it != text }
        } catch (e: Exception) {
            lastProblem = "request failed (${e.javaClass.simpleName}: ${e.message?.take(60)})"
            null
        }
    }

    override fun problem(): String? = lastProblem

    override fun availability(): String {
        ready()
        return lastProblem ?: "ready"
    }
}
