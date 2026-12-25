package tribixbite.cleverkeys.sentencefix

/**
 * RightSwipe: BERT's uncased WordPiece tokenizer, for MobileBERT.
 *
 * Text is lower-cased, accents are removed, and it is split on spaces and around every
 * punctuation mark. Each word is then cut greedily into the longest vocabulary pieces from
 * the left; pieces after the first carry a `##` prefix. A word that cannot be cut becomes
 * `[UNK]`. "invoice" becomes "in", "##vo", "##ice"; "unicode" is one piece.
 */
class WordPieceTokenizer(vocab: List<String>) {
    private val ids = HashMap<String, Int>(vocab.size * 2).apply {
        vocab.forEachIndexed { i, t -> put(t, i) }
    }
    private val tokens = vocab

    val cls = ids.getValue("[CLS]")
    val sep = ids.getValue("[SEP]")
    val mask = ids.getValue("[MASK]")
    val unk = ids.getValue("[UNK]")
    val pad = ids["[PAD]"] ?: 0

    /** The vocabulary text of [id] (continuation pieces keep their `##`). */
    fun token(id: Int): String? = tokens.getOrNull(id)

    /** Piece ids for [text] (no [CLS]/[SEP]). */
    fun encode(text: String): List<Int> {
        val out = ArrayList<Int>()
        for (word in basicSplit(text)) {
            if (word.length > 100) { out.add(unk); continue }
            var start = 0
            val pieces = ArrayList<Int>()
            var ok = true
            while (start < word.length) {
                var end = word.length
                var found = -1
                while (end > start) {
                    val sub = (if (start > 0) "##" else "") + word.substring(start, end)
                    val id = ids[sub]
                    if (id != null) { found = id; break }
                    end--
                }
                if (found < 0) { ok = false; break }
                pieces.add(found)
                start = end
            }
            if (ok) out.addAll(pieces) else out.add(unk)
        }
        return out
    }

    private fun basicSplit(text: String): List<String> {
        val folded = java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD)
            .filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
        val out = ArrayList<String>()
        val cur = StringBuilder()
        fun flush() { if (cur.isNotEmpty()) { out.add(cur.toString()); cur.setLength(0) } }
        for (ch in folded) {
            when {
                ch.isWhitespace() -> flush()
                isPunct(ch) -> { flush(); out.add(ch.toString()) }
                else -> cur.append(ch)
            }
        }
        flush()
        return out
    }

    private fun isPunct(ch: Char): Boolean {
        val c = ch.code
        if (c in 33..47 || c in 58..64 || c in 91..96 || c in 123..126) return true
        return when (Character.getType(ch).toByte()) {
            Character.CONNECTOR_PUNCTUATION, Character.DASH_PUNCTUATION, Character.START_PUNCTUATION,
            Character.END_PUNCTUATION, Character.INITIAL_QUOTE_PUNCTUATION, Character.FINAL_QUOTE_PUNCTUATION,
            Character.OTHER_PUNCTUATION -> true
            else -> false
        }
    }
}
