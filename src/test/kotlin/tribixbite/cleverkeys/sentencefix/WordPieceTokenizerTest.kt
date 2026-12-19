package tribixbite.cleverkeys.sentencefix

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/** RightSwipe: MobileBERT's WordPiece cuts, checked against the published vocabulary's ids. */
class WordPieceTokenizerTest {

    private val tok by lazy { WordPieceTokenizer(File("src/main/assets/llm/mobilebert-vocab.txt").readLines()) }

    @Test
    fun `words are cut into the longest pieces`() {
        assertThat(tok.encode("invoice")).containsExactly(1999, 6767, 6610).inOrder()
        assertThat(tok.encode("Overdue")).containsExactly(2058, 20041).inOrder()
        assertThat(tok.encode("Unicode")).containsExactly(27260)
        assertThat(tok.encode("amount")).containsExactly(3815)
        assertThat(tok.encode("encoding")).containsExactly(17181)
    }

    @Test
    fun `punctuation is split off and accents removed`() {
        assertThat(tok.encode("date.")).containsExactly(tok.encode("date").single(), tok.encode(".").single()).inOrder()
        assertThat(tok.encode("café")).isEqualTo(tok.encode("cafe"))
    }
}
