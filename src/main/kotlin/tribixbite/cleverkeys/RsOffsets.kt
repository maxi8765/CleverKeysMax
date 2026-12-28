package tribixbite.cleverkeys

/**
 * RightSwipe key offsets (spec, Swipe Geometry): every second letter key moves down and every
 * second letter row moves right, so straight swipe lines become zigzags with sharper corners.
 *
 * Horizontal: applied to the layout itself ([applyHorizontal]): the shifted row's keys narrow
 * so the row keeps its total width. Every geometry reader (drawing, touch, swipe decoder key
 * centres) then sees it with no further change.
 *
 * Vertical: the row keeps its band, and each letter key is drawn in part of it ([band]):
 * even letter keys in the top (1 - v), odd ones in the bottom (1 - v), so their centres differ
 * by v of the row height and the keyboard keeps its size. Column x-ranges do not change, so
 * touch lookup by column is unchanged; drawing and the key centres used by the swipe decoder
 * read [band].
 */
object RsOffsets {
    /** Largest vertical offset, as a fraction of the row height. */
    const val MAX_VERTICAL = 0.5f
    /** Largest horizontal offset, in key widths. */
    const val MAX_HORIZONTAL = 1.0f

    @Volatile var vertical: Float = 0f
        private set
    @Volatile var horizontal: Float = 0f
        private set

    fun set(verticalPercent: Int, horizontalPercent: Int) {
        vertical = (verticalPercent / 100f).coerceIn(0f, MAX_VERTICAL)
        horizontal = (horizontalPercent / 100f).coerceIn(0f, MAX_HORIZONTAL)
    }

    private fun isLetterKey(k: KeyboardData.Key): Boolean {
        val kv = k.keys[0] ?: return false
        if (kv.getKind() != KeyValue.Kind.Char) return false
        return kv.getChar().isLetter()
    }

    /** A row of the letter pane: five or more letter keys. */
    fun isLetterRow(row: KeyboardData.Row): Boolean = row.keys.count(::isLetterKey) >= 5

    /**
     * The part of its row band key [keyIndex] of [row] is drawn in: (top, height) as fractions
     * of the row height.
     */
    fun band(row: KeyboardData.Row, keyIndex: Int, v: Float = vertical): Pair<Float, Float> {
        if (v <= 0f || !isLetterRow(row)) return 0f to 1f
        val key = row.keys.getOrNull(keyIndex) ?: return 0f to 1f
        if (!isLetterKey(key)) return 0f to 1f
        var letterIndex = 0
        for (i in 0 until keyIndex) if (isLetterKey(row.keys[i])) letterIndex++
        return if (letterIndex % 2 == 1) v to (1f - v) else 0f to (1f - v)
    }

    /** [kw] with every second letter row moved right by [h] key widths, keeping row widths. */
    fun applyHorizontal(kw: KeyboardData, h: Float = horizontal): KeyboardData {
        if (h <= 0f) return kw
        var letterRow = 0
        val rows = kw.rows.map { row ->
            if (!isLetterRow(row)) return@map row
            val shifted = letterRow % 2 == 1
            letterRow++
            if (!shifted) return@map row
            val total = row.keys.sumOf { (it.width + it.shift).toDouble() }.toFloat()
            if (total <= h) return@map row
            val scale = (total - h) / total
            val keys = row.keys.mapIndexed { i, k ->
                KeyboardData.Key(k.keys, k.anticircle, k.keysflags, k.width * scale,
                    k.shift * scale + if (i == 0) h else 0f, k.indication, k.style)
            }
            KeyboardData.Row(keys, row.height, row.shift)
        }
        return kw.withRows(rows)
    }
}
