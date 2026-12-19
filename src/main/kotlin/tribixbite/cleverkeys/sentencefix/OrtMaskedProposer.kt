package tribixbite.cleverkeys.sentencefix

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.LongBuffer

/**
 * RightSwipe: MobileBERT proposals for a suspect word, using the words on BOTH sides of it.
 *
 * For each place, the whole word is replaced by one `[MASK]` and the model scores every
 * vocabulary piece there. Pieces that are whole words (no `##`, letters only) become
 * proposals. A word MobileBERT splits into several pieces ("invoice") cannot be proposed
 * this way; such words still reach the sentence check from the swipe decoder and SmolLM2.
 * All places run in one batch.
 */
class OrtMaskedProposer(
    private val env: OrtEnvironment,
    private val session: OrtSession,
    private val tokenizer: WordPieceTokenizer,
) : AutoCloseable {

    /** Up to [k] whole-word proposals per place in [places] of the sentence [words]. */
    fun propose(words: List<String>, places: List<Int>, k: Int): List<List<String>>? = try {
        val rows = places.map { p ->
            val ids = ArrayList<Int>().apply { add(tokenizer.cls) }
            var maskAt = -1
            for ((i, w) in words.withIndex()) {
                if (i == p) { maskAt = ids.size; ids.add(tokenizer.mask) } else ids.addAll(tokenizer.encode(w))
            }
            ids.add(tokenizer.sep)
            ids to maskAt
        }
        val len = rows.maxOf { it.first.size }
        val b = rows.size
        val shape = longArrayOf(b.toLong(), len.toLong())
        val input = LongArray(b * len) { tokenizer.pad.toLong() }
        val attn = LongArray(b * len)
        for ((r, row) in rows.withIndex()) for ((j, id) in row.first.withIndex()) {
            input[r * len + j] = id.toLong(); attn[r * len + j] = 1L
        }
        val tensors = ArrayList<OnnxTensor>()
        try {
            fun t(a: LongArray) = OnnxTensor.createTensor(env, LongBuffer.wrap(a), shape).also { tensors.add(it) }
            val feed = mapOf(
                "input_ids" to t(input),
                "attention_mask" to t(attn),
                "token_type_ids" to t(LongArray(b * len)),
            )
            session.run(feed, setOf("logits")).use { result ->
                val logits = (result.get("logits").get() as OnnxTensor).floatBuffer
                val vocab = logits.capacity() / (b * len)
                rows.mapIndexed { r, row ->
                    val base = (r * len + row.second) * vocab
                    val order = java.util.PriorityQueue<Int>(compareBy { logits.get(base + it) })
                    for (v in 0 until vocab) {
                        order.add(v)
                        if (order.size > k * 4) order.poll()
                    }
                    order.sortedByDescending { logits.get(base + it) }
                        .mapNotNull { v -> tokenizer.token(v)?.takeIf { s -> !s.startsWith("##") && s.all { it.isLetter() } } }
                        .take(k)
                }
            }
        } finally {
            tensors.forEach { it.close() }
        }
    } catch (e: Exception) {
        null
    }

    override fun close() = session.close()

    companion object {
        const val MODEL_ASSET = "llm/mobilebert-mlm-int8.onnx"
        const val VOCAB_ASSET = "llm/mobilebert-vocab.txt"

        fun create(modelPath: String, vocab: List<String>): OrtMaskedProposer {
            val env = OrtEnvironment.getEnvironment()
            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(2)
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            }
            return OrtMaskedProposer(env, env.createSession(modelPath, opts), WordPieceTokenizer(vocab))
        }
    }
}
