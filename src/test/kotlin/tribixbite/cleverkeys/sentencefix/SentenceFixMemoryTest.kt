package tribixbite.cleverkeys.sentencefix

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** [SentenceFixMemory]: recording accepted fixes and using them next time. */
class SentenceFixMemoryTest {

    private val tokens = listOf(
        SentenceToken.Swiped("Yeah", listOf("Yeah"), listOf(900)),
        SentenceToken.Swiped("in", listOf("in", "I'm"), listOf(520, 400)),
        SentenceToken.Swiped("placing", listOf("placing", "planning"), listOf(550, 380)),
        SentenceToken.Typed("on"),
    )
    private val repair = SentenceRepairResult(
        original = listOf("Yeah", "in", "placing", "on"),
        repaired = listOf("Yeah", "I'm", "planning", "on"),
        changedIndices = listOf(1, 2),
        gainNats = 7.0,
    )

    @Test
    fun `an accepted fix is remembered after its corrected previous word`() {
        val m = SentenceFixMemory()
        assertThat(m.recordRepair(tokens, repair)).isTrue()
        assertThat(m.entries).containsExactly("yeah|in|i'm", 1, "i'm|placing|planning", 1)
    }

    @Test
    fun `next time the remembered word is put first when the swipe offers it`() {
        val m = SentenceFixMemory().apply { recordRepair(tokens, repair) }
        assertThat(m.preferred("I'm", listOf("placing", "planning", "playing"))).isEqualTo("planning")
        // Another previous word, or a slate without the right word: no change.
        assertThat(m.preferred("we", listOf("placing", "planning"))).isNull()
        assertThat(m.preferred("I'm", listOf("placing", "playing"))).isNull()
    }

    @Test
    fun `remembered pairs raise the repair's score, capped`() {
        val m = SentenceFixMemory()
        repeat(5) { m.record("i'm", "placing", "planning") }
        assertThat(m.bonus("I'm", "planning")).isEqualTo(SentenceFixMemory.MAX_BONUS_NATS)
        assertThat(m.bonus("we", "planning")).isEqualTo(0.0)
        val boosted = m.boost { _, _ -> -10.0 }
        assertThat(boosted.logProb("i'm", "planning")).isEqualTo(-10.0 + SentenceFixMemory.MAX_BONUS_NATS)
    }

    @Test
    fun `typed words are not learned from`() {
        val typed = tokens.toMutableList().apply { this[2] = SentenceToken.Typed("placing") }
        val m = SentenceFixMemory()
        m.recordRepair(typed, repair)
        assertThat(m.entries.keys).containsExactly("yeah|in|i'm")
    }

    @Test
    fun `entries survive a save and load`() {
        val m = SentenceFixMemory().apply { recordRepair(tokens, repair); record("i'm", "placing", "planning") }
        val restored = SentenceFixMemory(SentenceFixMemory.parse(SentenceFixMemory.format(m.entries)))
        assertThat(restored.entries).isEqualTo(m.entries)
    }
}
