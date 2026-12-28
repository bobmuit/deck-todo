package app.vinkje.domain

/** Cuts a transcribed sentence into tasks: "Melk, eieren en brood." is three of them. */
object SpokenItems {
    private val SENTENCE_END = Regex("""\.+(?=\s|$)|\n""")

    /** Not the comma in "1,5 liter". */
    private val COMMA = Regex("""(?<!\d),|,(?!\d)""")
    private val AND = Regex("""\s+en\s+""", RegexOption.IGNORE_CASE)
    private val LEADING_AND = Regex("""^en\s+""", RegexOption.IGNORE_CASE)

    fun split(text: String): List<String> = text.split(SENTENCE_END)
        .flatMap(::splitSentence)
        .map { it.trim().replace(LEADING_AND, "").replaceFirstChar(Char::uppercaseChar) }
        .filter { item -> item.any(Char::isLetterOrDigit) }

    private fun splitSentence(sentence: String): List<String> {
        val pieces = sentence.split(COMMA).filter { it.isNotBlank() }
        val last = pieces.lastOrNull()?.trim() ?: return emptyList()
        return pieces.dropLast(1) + splitAnd(last, enumeration = pieces.size > 1)
    }

    /**
     * "en" separates tasks between single words ("melk en brood") and at the end of an
     * enumeration; otherwise it belongs to the task ("Jan en Piet bellen").
     */
    private fun splitAnd(piece: String, enumeration: Boolean): List<String> {
        val parts = piece.split(AND)
        if (parts.none { it.contains(' ') }) return parts
        val last = AND.findAll(piece).lastOrNull()
        if (!enumeration || last == null) return listOf(piece)
        return listOf(piece.substring(0, last.range.first), piece.substring(last.range.last + 1))
    }
}
