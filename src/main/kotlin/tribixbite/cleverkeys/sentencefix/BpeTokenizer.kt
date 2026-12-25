package tribixbite.cleverkeys.sentencefix

/**
 * The SmolLM2 tokenizer (byte-level BPE, GPT-2 style), for [OrtSentenceScorer]. Pure JVM.
 *
 * It reproduces the model's own `tokenizer.json` pipeline, which has no normaliser:
 *  1. Digits: every digit is a piece of its own.
 *  2. ByteLevel: each piece is split by the GPT-2 pattern (contractions, a space plus letters,
 *     a space plus digits, a space plus other symbols, runs of spaces), then every UTF-8 byte is
 *     mapped to a printable character (space becomes `Ġ`).
 *  3. BPE: adjacent symbols are merged in [merges] rank order until no ranked pair is left, and
 *     each final symbol is looked up in [vocab].
 *
 * [vocab] is the token list in id order (`vocab.txt`, one per line) and [merges] the merge
 * rules in rank order (`merges.txt`, "left right" per line), both written from the model's
 * `tokenizer.json`. A symbol missing from the vocabulary is skipped (it cannot happen for
 * byte-level BPE, whose 256 byte symbols are all in the vocabulary).
 */
class BpeTokenizer(vocab: List<String>, merges: List<String>) {

    private val ids: Map<String, Int> = HashMap<String, Int>(vocab.size * 2).apply {
        vocab.forEachIndexed { i, t -> put(t, i) }
    }
    private val ranks: Map<String, Int> = HashMap<String, Int>(merges.size * 2).apply {
        merges.forEachIndexed { i, m -> if (m.isNotBlank()) put(m, i) }
    }
    private val cache = HashMap<String, IntArray>()
    private val vocabList: List<String> = vocab

    /** The text of token [id] (byte-level symbols decoded, so `Ġdate` is " date"), or null. */
    fun tokenText(id: Int): String? {
        val sym = vocabList.getOrNull(id) ?: return null
        val bytes = ByteArray(sym.length)
        for ((i, c) in sym.withIndex()) {
            val b = BYTE_OF[c] ?: return null
            bytes[i] = b.toByte()
        }
        return try {
            java.nio.charset.StandardCharsets.UTF_8.newDecoder()
                .decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        } catch (e: java.nio.charset.CharacterCodingException) {
            null
        }
    }

    /** Token ids of [text] (no BOS; the scorer adds it). */
    fun encode(text: String): IntArray {
        val out = ArrayList<Int>()
        for (piece in splitDigits(text)) {
            val m = PATTERN.matcher(piece)
            while (m.find()) {
                val word = m.group()
                val toks = cache.getOrPut(word) { bpe(byteLevel(word)) }
                for (t in toks) out.add(t)
            }
        }
        return out.toIntArray()
    }

    private fun bpe(symbols: List<String>): IntArray {
        val parts = symbols.toMutableList()
        while (parts.size > 1) {
            var bestRank = Int.MAX_VALUE
            var bestAt = -1
            for (i in 0 until parts.size - 1) {
                val r = ranks[parts[i] + " " + parts[i + 1]] ?: continue
                if (r < bestRank) {
                    bestRank = r
                    bestAt = i
                }
            }
            if (bestAt < 0) break
            // Merge every occurrence of the best pair, left to right (the standard BPE step).
            val a = parts[bestAt]
            val b = parts[bestAt + 1]
            val merged = ArrayList<String>(parts.size)
            var i = 0
            while (i < parts.size) {
                if (i < parts.size - 1 && parts[i] == a && parts[i + 1] == b) {
                    merged.add(a + b)
                    i += 2
                } else {
                    merged.add(parts[i])
                    i++
                }
            }
            parts.clear()
            parts.addAll(merged)
        }
        return parts.mapNotNull { ids[it] }.toIntArray()
    }

    companion object {
        /** The GPT-2 pre-tokenisation pattern used by the ByteLevel step. */
        private val PATTERN = java.util.regex.Pattern.compile(
            "'s|'t|'re|'ve|'m|'ll|'d| ?\\p{L}+| ?\\p{N}+| ?[^\\s\\p{L}\\p{N}]+|\\s+(?!\\S)|\\s+"
        )

        /** GPT-2's byte-to-character map: printable bytes map to themselves, the rest to 256+. */
        private val BYTE_CHARS: CharArray = CharArray(256).also { table ->
            val keep = (('!'.code..'~'.code) + ('¡'.code..'¬'.code) + ('®'.code..'ÿ'.code)).toSet()
            var extra = 0
            for (b in 0 until 256) {
                table[b] = if (b in keep) b.toChar() else (256 + extra++).toChar()
            }
        }

        /** [word]'s UTF-8 bytes as byte-level symbols, one per byte. */
        private val BYTE_OF: Map<Char, Int> by lazy {
            HashMap<Char, Int>(512).apply { for (b in 0 until 256) put(BYTE_CHARS[b], b) }
        }

        fun byteLevel(word: String): List<String> =
            word.toByteArray(Charsets.UTF_8).map { BYTE_CHARS[it.toInt() and 0xFF].toString() }

        /** The Digits pre-tokeniser with individual digits: each digit alone, other runs kept. */
        fun splitDigits(text: String): List<String> {
            val out = ArrayList<String>()
            val run = StringBuilder()
            for (c in text) {
                if (c.isDigit()) {
                    if (run.isNotEmpty()) {
                        out.add(run.toString())
                        run.setLength(0)
                    }
                    out.add(c.toString())
                } else {
                    run.append(c)
                }
            }
            if (run.isNotEmpty()) out.add(run.toString())
            return out
        }
    }
}
