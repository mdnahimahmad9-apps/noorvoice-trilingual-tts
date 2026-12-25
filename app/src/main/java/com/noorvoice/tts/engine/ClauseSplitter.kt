package com.noorvoice.tts.engine

/** Splits long text into natural clauses for streaming synthesis. */
object ClauseSplitter {

    private const val DEFAULT_MAX_CHARS = 180
    private val BREAK_CHARS = charArrayOf(',', '.', '\u0964', '?', '!', '\u060C', '\u061F', ';', ':', '\n')

    fun split(text: String, maxChars: Int = DEFAULT_MAX_CHARS): List<String> {
        val clauses = ArrayList<String>(8)
        val buffer = StringBuilder()
        for (c in text) {
            buffer.append(c)
            val hardBreak = c in BREAK_CHARS
            val tooLong = buffer.length >= maxChars
            if (hardBreak || tooLong) {
                emit(clauses, buffer.toString(), maxChars)
                buffer.setLength(0)
            }
        }
        emit(clauses, buffer.toString(), maxChars)
        return clauses
    }

    private fun emit(clauses: MutableList<String>, raw: String, maxChars: Int) {
        var remainder = raw.trim()
        if (remainder.isEmpty()) return
        while (remainder.length > maxChars) {
            var cut = remainder.lastIndexOf(' ', maxChars)
            if (cut <= 0) cut = maxChars
            val head = remainder.substring(0, cut).trim()
            if (head.isNotEmpty()) clauses.add(head)
            remainder = remainder.substring(cut).trim()
        }
        if (remainder.isNotEmpty()) clauses.add(remainder)
    }
}
