package tribixbite.cleverkeys.sentencefix

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import tribixbite.cleverkeys.StaticContextLm
import tribixbite.cleverkeys.StaticLmLanguageData
import tribixbite.cleverkeys.sentencefix.SentenceText.SwipedWord

/**
 * [SentenceRepair] and [SentenceText]: the search, its guards, the sentence read-back and the
 * edit plan. The swipe slates are hand-made (the engine is not run); the language model is the
 * shipped English static LM, so these pins also say what the shipped model supports.
 */
class SentenceRepairTest {

    private val en: WordContextLm by lazy {
        SentenceRepair.forStaticLm(StaticContextLm.parse(StaticLmLanguageData.asset("en").readBytes()))
    }

    private fun sw(word: String, vararg slate: Pair<String, Int>) =
        SwipedWord(word, slate.map { it.first }, slate.map { it.second })

    /** The maintainer's report: "Yeah in placing on that keep me up to Tara". */
    private val reportSwipes = listOf(
        sw("Yeah", "Yeah" to 900, "Yes" to 50),
        sw("in", "in" to 520, "I'm" to 400, "im" to 40),
        sw("placing", "placing" to 550, "planning" to 380, "playing" to 50),
        sw("on", "on" to 900, "in" to 60),
        sw("that", "that" to 950, "than" to 30),
        sw("keep", "keep" to 900, "kept" to 60),
        sw("me", "me" to 950),
        sw("up", "up" to 900, "us" to 50),
        sw("to", "to" to 900),
        sw("Tara", "Tara" to 600, "date" to 200, "tar" to 100),
    )
    private val reportText = "Yeah in placing on that keep me up to Tara "

    @Test
    fun `mid-sentence the settled words are repaired and the newest word is kept`() {
        val s = SentenceText.assemble(reportText, reportSwipes)
        val r = SentenceRepair.repair(s.tokens, en, settledCount = s.tokens.size - 1)!!
        assertThat(r.repaired.joinToString(" ")).isEqualTo("Yeah I'm planning on that keep me up to Tara")
        assertThat(r.changedIndices).containsExactly(1, 2).inOrder()
        assertThat(r.label).isEqualTo("I'm planning")
    }

    @Test
    fun `a closed sentence may also repair its last word, in the slate's own case`() {
        val s = SentenceText.assemble(reportText, reportSwipes)
        val r = SentenceRepair.repair(s.tokens, en)!!
        assertThat(r.repaired.last()).isEqualTo("date")
        assertThat(r.label).isEqualTo("I'm planning … date")
    }

    @Test
    fun `a sentence that reads fine is left alone`() {
        val swipes = listOf(
            sw("I", "I" to 900),
            sw("am", "am" to 800, "an" to 150),
            sw("going", "going" to 900, "giving" to 60),
            sw("home", "home" to 700, "hope" to 250),
        )
        val s = SentenceText.assemble("I am going home", swipes)
        assertThat(SentenceRepair.repair(s.tokens, en)).isNull()
    }

    @Test
    fun `typed words are never changed`() {
        // Same text, but `in placing` typed: nothing swiped there may change.
        val swipes = reportSwipes.filterNot { it.word == "in" || it.word == "placing" }
        val s = SentenceText.assemble(reportText, swipes)
        assertThat(s.tokens[1]).isInstanceOf(SentenceToken.Typed::class.java)
        assertThat(s.tokens[2]).isInstanceOf(SentenceToken.Typed::class.java)
        val r = SentenceRepair.repair(s.tokens, en, settledCount = s.tokens.size - 1)
        assertThat(r?.changedIndices.orEmpty()).containsNoneOf(1, 2)
    }

    @Test
    fun `a reading the swipe barely considered is never chosen`() {
        val lm = WordContextLm { prev, w -> if (prev == "i'm" && w == "planning") 0.0 else -10.0 }
        val tokens = listOf(
            SentenceToken.Typed("I'm"),
            SentenceToken.Swiped("placing", listOf("placing", "planning"), listOf(1000, 5)),
        )
        assertThat(SentenceRepair.repair(tokens, lm)).isNull()
    }

    @Test
    fun `the gain must clear the margin`() {
        // planning beats placing by 2 nats of LM, minus 0.37 of swipe evidence: below 2.5.
        val lm = WordContextLm { prev, w -> if (prev == "i'm" && w == "planning") -8.0 else -10.0 }
        val tokens = listOf(
            SentenceToken.Typed("I'm"),
            SentenceToken.Swiped("placing", listOf("placing", "planning"), listOf(550, 380)),
        )
        assertThat(SentenceRepair.repair(tokens, lm)).isNull()
    }

    @Test
    fun `case follows the slate, except caps lock and the first word`() {
        assertThat(SentenceRepair.matchCase("date", "Tara", sentenceStart = false)).isEqualTo("date")
        assertThat(SentenceRepair.matchCase("yes", "Yeah", sentenceStart = true)).isEqualTo("Yes")
        assertThat(SentenceRepair.matchCase("planning", "PLACING", sentenceStart = false)).isEqualTo("PLANNING")
        assertThat(SentenceRepair.matchCase("I'm", "in", sentenceStart = false)).isEqualTo("I'm")
    }

    @Test
    fun `the current sentence starts after the last sentence end`() {
        val words = SentenceText.currentSentenceWords("Done. Then we left, ok")
        assertThat(words.map { it.text }).containsExactly("Then", "we", "left", "ok").inOrder()
        assertThat(SentenceText.currentSentenceWords("All done. ")).isEmpty()
    }

    @Test
    fun `the edit rewrites from the first change and keeps the punctuation between words`() {
        val text = "Hi. Yeah in placing on, that "
        val swipes = listOf(sw("in", "in" to 1), sw("placing", "placing" to 1), sw("on", "on" to 1), sw("that", "that" to 1))
        val s = SentenceText.assemble(text, swipes)
        val repair = SentenceRepairResult(
            original = listOf("Yeah", "in", "placing", "on", "that"),
            repaired = listOf("Yeah", "I'm", "planning", "on", "that"),
            changedIndices = listOf(1, 2),
            gainNats = 5.0,
        )
        val edit = SentenceText.planEdit(text, s.words, repair)!!
        assertThat(text.dropLast(edit.deleteBeforeCursor) + edit.insert).isEqualTo("Hi. Yeah I'm planning on, that ")
    }

    @Test
    fun `no edit when the editor changed since the sentence was read`() {
        val s = SentenceText.assemble(reportText, reportSwipes)
        val r = SentenceRepair.repair(s.tokens, en, settledCount = s.tokens.size - 1)!!
        assertThat(SentenceText.planEdit("Yeah in placing on that keep me up", s.words, r)).isNull()
        assertThat(SentenceText.planEdit(reportText.replace("placing", "placingx"), s.words, r)).isNull()
    }

    @Test
    fun `a swipe whose word was edited in the editor counts as typed`() {
        val s = SentenceText.assemble("Yeah ok", listOf(sw("Yeah", "Yeah" to 900), sw("okay", "okay" to 900)))
        assertThat(s.tokens[1]).isEqualTo(SentenceToken.Typed("ok"))
        // The edited swipe is skipped, so the swipe before it still matches its word.
        assertThat(s.tokens[0]).isInstanceOf(SentenceToken.Swiped::class.java)
    }
}
