package io.github.raccoon00.papyrus.core.util

import java.net.URI

/**
 * Finds and repairs the first web URL in a reference string.
 *
 * PDF text extraction inserts spaces at line breaks, which splits URLs into
 * fragments such as "https://transformer-circuits. pub/2024/...". The helper
 * joins plausible fragments back together before validating the result.
 */
object ReferenceUrl {
    private val start = Regex("""(?:\bhttps?://|\bwww\.)""", RegexOption.IGNORE_CASE)
    private val token = Regex("""^[A-Za-z0-9._~:/?#\[\]@!$&'()*+,;=%<>-]+$""")
    private val year = Regex("""^(?:19|20)\d{2}[.,;:]?$""")
    private val stopWords = setOf(
        "and", "or", "in", "for", "to", "of", "the", "with", "on", "at", "by", "from",
        "under", "anonymous", "proceedings", "conference", "journal", "volume", "pages",
    )

    fun extract(rawText: String): String? {
        val match = start.find(rawText) ?: return null
        val schemeLess = match.value.startsWith("www.", ignoreCase = true)
        val source = if (schemeLess) {
            "https://" + rawText.substring(match.range.first)
        } else {
            rawText.substring(match.range.first)
        }
        val tokens = source.split(Regex("""\s+"""))
        if (tokens.isEmpty()) return null

        val joined = StringBuilder(tokens.first().trimStart('<'))
        for (index in 1 until tokens.size) {
            val next = tokens[index].trim()
            if (!continues(joined.toString(), next)) break
            joined.append(next)
        }
        return normalize(joined.toString())
    }

    fun normalize(url: String): String? {
        var value = url.trim().trimStart('<').trimEnd('>', '"', '\'')
        if (value.startsWith("www.", ignoreCase = true)) {
            value = "https://$value"
        }
        if (!value.startsWith("http://", ignoreCase = true) &&
            !value.startsWith("https://", ignoreCase = true)
        ) {
            return null
        }
        value = trimTrailingPunctuation(value)
        val parsed = runCatching { URI(value) }.getOrNull() ?: return null
        if (parsed.scheme?.lowercase() !in setOf("http", "https")) return null
        if (parsed.host.isNullOrBlank()) return null
        return value
    }

    private fun continues(previous: String, next: String): Boolean {
        if (!token.matches(next)) return false
        if (year.matches(next)) return false

        val previousEndsWithSeparator = previous.endsWith('/') ||
            previous.endsWith('?') ||
            previous.endsWith('=') ||
            previous.endsWith('&') ||
            previous.endsWith('#') ||
            previous.endsWith('%') ||
            previous.endsWith('+') ||
            previous.endsWith('~')
        if (previousEndsWithSeparator) {
            return !isPlainWord(next)
        }

        val previousEndsWithPunctuation = previous.endsWith('.') ||
            previous.endsWith('-') ||
            previous.endsWith('_')
        if (!previousEndsWithPunctuation) return false
        if (next.firstOrNull()?.isUpperCase() == true) {
            val hyphenatedContinuation = (previous.endsWith('-') || previous.endsWith('_')) &&
                next.any { it in "/.=-_" }
            if (!hyphenatedContinuation) return false
        }
        if (next.lowercase() in stopWords) return false
        return next.any { it in "/.=_-#%?&" } || next.length > 8
    }

    private fun isPlainWord(value: String): Boolean =
        value.length <= 12 && value.all { it.isLetter() } && value.lowercase() in stopWords

    private fun trimTrailingPunctuation(value: String): String {
        var end = value.length
        while (end > 0 && value[end - 1] in ".,;:") end--
        if (end > 0 && value[end - 1] == ')') {
            val open = value.substring(0, end).count { it == '(' }
            val close = value.substring(0, end).count { it == ')' }
            if (close > open) end--
        }
        if (end > 0 && value[end - 1] == ']') {
            val open = value.substring(0, end).count { it == '[' }
            val close = value.substring(0, end).count { it == ']' }
            if (close > open) end--
        }
        if (end > 0 && value[end - 1] == '}') {
            val open = value.substring(0, end).count { it == '{' }
            val close = value.substring(0, end).count { it == '}' }
            if (close > open) end--
        }
        return value.substring(0, end)
    }
}
