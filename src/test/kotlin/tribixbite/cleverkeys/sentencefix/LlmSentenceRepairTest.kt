package tribixbite.cleverkeys.sentencefix

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/**
 * [BpeTokenizer] against ids from the reference `tokenizers` library, and [LlmSentenceRepair]
 * with a stand-in scorer (the ONNX model itself is not in the repository).
 */
class LlmSentenceRepairTest {

    private val tokenizer by lazy {
        BpeTokenizer(File("src/main/assets/llm/vocab.txt").readLines(), File("src/main/assets/llm/merges.txt").readLines())
    }

    @Test
    fun `the tokenizer matches the reference ids`() {
        assertThat(tokenizer.encode("Yeah I'm planning on that keep me up to date").toList())
            .containsExactly(48954, 339, 5248, 3946, 335, 338, 1446, 549, 614, 288, 3688).inOrder()
        assertThat(tokenizer.encode("Hello world, it's 2026!").toList())
            .containsExactly(19556, 905, 28, 357, 506, 216, 34, 32, 34, 38, 17).inOrder()
        assertThat(tokenizer.encode("  double  spaces").toList()).containsExactly(216, 5561, 216, 5600).inOrder()
    }

    /** Scores a sentence by how many of [good] words it contains (a stand-in for the model). */
    private fun scorer(vararg good: String) = SentenceScorer { s ->
        s.map { sentence -> sentence.split(" ").count { it in good } * 10.0 }.toDoubleArray()
    }

    private val flat = WordContextLm { _, _ -> -5.0 }

    private val tokens = listOf(
        SentenceToken.Swiped("Yeah", listOf("Yeah"), listOf(900)),
        SentenceToken.Swiped("in", listOf("in", "I'm"), listOf(520, 400)),
        SentenceToken.Swiped("placing", listOf("placing", "planning"), listOf(550, 380)),
        SentenceToken.Swiped("on", listOf("on"), listOf(900)),
        SentenceToken.Swiped("Tara", listOf("Tara", "date"), listOf(600, 200)),
    )

    @Test
    fun `the model's preferred reading is offered, several fixes at once`() {
        val r = LlmSentenceRepair.repair(tokens, tokens.size, scorer("I'm", "planning", "date"), flat, null)!!
        assertThat(r.repaired).containsExactly("Yeah", "I'm", "planning", "on", "date").inOrder()
    }

    @Test
    fun `nothing is offered when the model prefers what was typed`() {
        assertThat(LlmSentenceRepair.repair(tokens, tokens.size, scorer("in", "placing"), flat, null)).isNull()
    }

    @Test
    fun `the newest word is left alone while the sentence is open`() {
        val r = LlmSentenceRepair.repair(tokens, tokens.size - 1, scorer("I'm", "planning", "date"), flat, null)!!
        assertThat(r.repaired.last()).isEqualTo("Tara")
    }

    @Test
    fun `no model, no repair`() {
        assertThat(LlmSentenceRepair.repair(tokens, tokens.size, { null }, flat, null)).isNull()
    }
}
