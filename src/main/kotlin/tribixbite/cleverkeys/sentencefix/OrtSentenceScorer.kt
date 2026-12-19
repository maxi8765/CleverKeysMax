package tribixbite.cleverkeys.sentencefix

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.exp
import kotlin.math.ln

/**
 * [SentenceScorer] running SmolLM2-135M (onnx-community/SmolLM2-135M-ONNX, `model_int8.onnx`,
 * Apache-2.0) with ONNX Runtime, on the phone.
 *
 * Each sentence is tokenised ([BpeTokenizer]), prefixed with the model's BOS token (id 0,
 * `<|endoftext|>`) and run in one pass with an empty key/value cache. The sentence's score is the
 * sum over its tokens of ln P(token | everything before it), read from the logits by a
 * log-softmax. Sentences go through in batches of [BATCH] (right-padded, attention mask marks
 * the real tokens) to bound the logits buffer (batch x length x 49152 floats).
 */
class OrtSentenceScorer(modelPath: String, private val tokenizer: BpeTokenizer) : SentenceScorer, AutoCloseable {

    private val env: OrtEnvironment = OrtEnvironment.getEnvironment()
    private val session: OrtSession = env.createSession(
        modelPath,
        OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(2)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        },
    )

    /** The empty-cache inputs: name -> shape with batch (dim 0) and past length (dim 2) open. */
    private val pastInputs: List<Pair<String, LongArray>> = session.inputInfo
        .filterKeys { it.startsWith("past_key_values") }
        .map { (name, info) -> name to (info.info as TensorInfo).shape }

    override fun logProbs(sentences: List<String>): DoubleArray? = try {
        val out = DoubleArray(sentences.size)
        var start = 0
        while (start < sentences.size) {
            val end = minOf(start + BATCH, sentences.size)
            scoreBatch(sentences.subList(start, end)).copyInto(out, start)
            start = end
        }
        out
    } catch (e: Exception) {
        null
    }

    /**
     * RightSwipe: what the model expects at each of [positions] in the sentence [words]: up to
     * [k] whole words (lowercase) with ln P, read from one pass over the sentence as it stands.
     * Only words that are a single model token are proposed (most common English words are).
     */
    fun nextWords(words: List<String>, positions: List<Int>, k: Int): List<Map<String, Double>>? = try {
        val ids = ArrayList<Int>().apply { add(BOS) }
        val starts = IntArray(words.size)
        for ((i, w) in words.withIndex()) {
            starts[i] = ids.size
            for (t in tokenizer.encode(if (i == 0) w else " $w")) ids.add(t)
        }
        val n = ids.size
        val shape = longArrayOf(1L, n.toLong())
        val tensors = ArrayList<OnnxTensor>()
        try {
            val feed = LinkedHashMap<String, OnnxTensor>()
            fun put(name: String, t: OnnxTensor) { tensors.add(t); feed[name] = t }
            put("input_ids", OnnxTensor.createTensor(env, LongBuffer.wrap(LongArray(n) { ids[it].toLong() }), shape))
            put("attention_mask", OnnxTensor.createTensor(env, LongBuffer.wrap(LongArray(n) { 1L }), shape))
            put("position_ids", OnnxTensor.createTensor(env, LongBuffer.wrap(LongArray(n) { it.toLong() }), shape))
            for ((name, s) in pastInputs) {
                val dims = s.copyOf().also { it[0] = 1L; it[2] = 0L }
                put(name, OnnxTensor.createTensor(env, FloatBuffer.allocate(0), dims))
            }
            session.run(feed, setOf("logits")).use { result ->
                val logits = (result.get("logits").get() as OnnxTensor).floatBuffer
                val vocab = logits.capacity() / n
                positions.map { pos ->
                    val base = (starts[pos] - 1) * vocab
                    var max = Float.NEGATIVE_INFINITY
                    for (v in 0 until vocab) { val x = logits.get(base + v); if (x > max) max = x }
                    var z = 0.0
                    for (v in 0 until vocab) z += exp((logits.get(base + v) - max).toDouble())
                    val lnZ = ln(z)
                    // The best tokens first; keep those that are a whole word in this place.
                    val order = java.util.PriorityQueue<Int>(compareBy { logits.get(base + it) })
                    for (v in 0 until vocab) {
                        order.add(v)
                        if (order.size > k * 6) order.poll()
                    }
                    val out = HashMap<String, Double>()
                    for (v in order) {
                        val text = tokenizer.tokenText(v) ?: continue
                        val word = if (pos == 0) text else if (text.startsWith(' ')) text.substring(1) else continue
                        if (word.isEmpty() || !word.all { it.isLetter() || it == '\'' }) continue
                        out.merge(word.lowercase(), (logits.get(base + v) - max) - lnZ, ::maxOf)
                    }
                    out.entries.sortedByDescending { it.value }.take(k).associate { it.key to it.value }
                }
            }
        } finally {
            tensors.forEach { it.close() }
        }
    } catch (e: Exception) {
        null
    }

    private fun scoreBatch(sentences: List<String>): DoubleArray {
        val ids = sentences.map { intArrayOf(BOS) + tokenizer.encode(it) }
        val b = ids.size
        val n = ids.maxOf { it.size }
        val inputIds = LongArray(b * n)
        val mask = LongArray(b * n)
        val positions = LongArray(b * n)
        for ((i, seq) in ids.withIndex()) {
            for (t in 0 until n) {
                positions[i * n + t] = t.toLong()
                if (t < seq.size) {
                    inputIds[i * n + t] = seq[t].toLong()
                    mask[i * n + t] = 1
                }
            }
        }
        val shape = longArrayOf(b.toLong(), n.toLong())
        val tensors = ArrayList<OnnxTensor>()
        try {
            val feed = LinkedHashMap<String, OnnxTensor>()
            fun put(name: String, t: OnnxTensor) {
                tensors.add(t)
                feed[name] = t
            }
            put("input_ids", OnnxTensor.createTensor(env, LongBuffer.wrap(inputIds), shape))
            put("attention_mask", OnnxTensor.createTensor(env, LongBuffer.wrap(mask), shape))
            put("position_ids", OnnxTensor.createTensor(env, LongBuffer.wrap(positions), shape))
            for ((name, s) in pastInputs) {
                val dims = s.copyOf().also { it[0] = b.toLong(); it[2] = 0L }
                put(name, OnnxTensor.createTensor(env, FloatBuffer.allocate(0), dims))
            }
            session.run(feed, setOf("logits")).use { result ->
                val logits = (result.get("logits").get() as OnnxTensor).floatBuffer
                val vocab = (logits.capacity() / (b * n))
                val scores = DoubleArray(b)
                for ((i, seq) in ids.withIndex()) {
                    var sum = 0.0
                    for (t in 0 until seq.size - 1) {
                        val base = (i * n + t) * vocab
                        var max = Float.NEGATIVE_INFINITY
                        for (v in 0 until vocab) {
                            val x = logits.get(base + v)
                            if (x > max) max = x
                        }
                        var z = 0.0
                        for (v in 0 until vocab) z += exp((logits.get(base + v) - max).toDouble())
                        sum += (logits.get(base + seq[t + 1]) - max) - ln(z)
                    }
                    scores[i] = sum
                }
                return scores
            }
        } finally {
            tensors.forEach { it.close() }
        }
    }

    override fun close() {
        session.close()
    }

    companion object {
        const val BOS = 0
        const val BATCH = 4

        /** Asset paths (put there by the build: `.github/workflows/build-apk.yml`). */
        const val MODEL_ASSET = "llm/smollm2-135m-int8.onnx"
        const val VOCAB_ASSET = "llm/vocab.txt"
        const val MERGES_ASSET = "llm/merges.txt"
    }
}
