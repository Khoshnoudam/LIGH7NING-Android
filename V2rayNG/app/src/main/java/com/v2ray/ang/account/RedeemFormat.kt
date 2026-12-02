package com.v2ray.ang.account

internal object RedeemFormat {
    const val length = 16
    private val codeOnly = Regex("""[A-Za-z0-9\s-]+""")
    private val blockSeparators = Regex("""[-\s]+""")
    private val codeWithinMessage = Regex("""(?<![A-Za-z0-9])(?:[A-Za-z0-9]{4}(?:[-\s]+[A-Za-z0-9]{4}){3}|[A-Za-z0-9]{16})(?![A-Za-z0-9])""")
    private val formattedWithinMessage = Regex("""(?<![A-Za-z0-9-])(?:[A-Za-z0-9]{4}(?:\s*-\s*[A-Za-z0-9]{4}){3}|[A-Za-z0-9]{16})(?![A-Za-z0-9-])""")

    data class Edit(val raw: String, val cursor: Int)

    fun normalize(source: String, cursor: Int = source.length, paste: Boolean = false): Edit? {
        if (source.isBlank()) return Edit("", 0)
        if (!codeOnly.matches(source)) {
            if (!paste) return null
            return extract(source)?.let { Edit(it, it.length) }
        }
        val raw = characters(source)
        if (raw.length > length) {
            if (!paste) return null
            if (source.trim().split(blockSeparators).all { it.length in 1..4 }) return null
            return extract(source)?.let { Edit(it, it.length) }
        }
        return Edit(raw, characters(source.take(cursor.coerceIn(0, source.length))).length)
    }

    private fun extract(source: String): String? {
        // A plain malformed code must never turn into a shorter valid-looking one.
        if ('\n' !in source && source.all { it.isLetterOrDigit() || it == ' ' || it == '-' }) {
            return formattedWithinMessage.findAll(source).singleOrNull()?.let { match ->
                val remainder = source.removeRange(match.range).trim()
                val clearlyMessage = remainder.any { it.isWhitespace() } && remainder.any { it.isLetter() }
                if (clearlyMessage) characters(match.value) else null
            }
        }
        val matches = formattedWithinMessage.findAll(source).toList()
        if (matches.size > 1) return null
        if (matches.size == 1) return characters(matches.single().value)
        return codeWithinMessage.findAll(source).singleOrNull()?.let { match ->
            // Accept whitespace-separated groups on their own line of a surrounding message.
            val lineStart = source.lastIndexOf('\n', match.range.first - 1) + 1
            val lineEnd = source.indexOf('\n', match.range.last + 1).let { if (it < 0) source.length else it }
            if (source.substring(lineStart, lineEnd).trim() == match.value.trim()) characters(match.value) else null
        }
    }

    fun display(raw: String): String = raw.chunked(4).joinToString("-")

    fun separators(rawLength: Int): List<Int> = listOf(4, 8, 12).filter { it < rawLength }

    fun exceedsLimitWhileTyping(source: String): Boolean = source.length > length &&
        source.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' }

    private fun characters(source: String): String =
        source.filter { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' }.uppercase(java.util.Locale.ROOT)
}
