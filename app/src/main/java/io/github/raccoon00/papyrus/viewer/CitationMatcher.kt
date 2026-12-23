package io.github.raccoon00.papyrus.viewer

import io.github.raccoon00.papyrus.core.db.PaperReferenceEntity
import io.github.raccoon00.papyrus.discovery.findReferenceYear
import io.github.raccoon00.papyrus.pdf.PdfChar
import io.github.raccoon00.papyrus.pdf.PdfNormalizedRect
import java.text.Normalizer
import java.util.Locale

internal data class AuthorYearCitationMatch(
    val label: String,
    val marker: String,
    val references: List<PaperReferenceEntity>,
)

internal data class CitationYear(
    val year: Int,
    val suffix: Char? = null,
)

internal object CitationMatcher {
    private const val AUTHOR_NAME = """[A-Z][\p{L}'’\-]{1,}"""
    private val parenthetical = Regex("""\(([^()]{2,240})\)""")
    private val narrative = Regex(
        """(?<![(\w])($AUTHOR_NAME(?:(?:\s+et\s+al\.?)|(?:\s+(?:and|&)\s+$AUTHOR_NAME)|(?:\s*,\s*$AUTHOR_NAME)+\s*,?\s*(?:and|&)\s+$AUTHOR_NAME)?)\s*\(([^()]{1,80})\)""",
    )
    private val yearInText = Regex("""(?<!\d)(?:19|20)\d{2}[a-z]?\b""", RegexOption.IGNORE_CASE)
    private val fullYearPrefix = Regex("""^(?:19|20)\d{2}[a-z]?(?![a-z0-9])""", RegexOption.IGNORE_CASE)
    private val suffixLetter = Regex("""^[a-z]$""", RegexOption.IGNORE_CASE)
    private val trailingMarker = Regex("""^\s*(?:\[\d+]|\d+\.)\s*""")
    private val leadingCitationPrefix = Regex(
        """^\s*(?:(?:see|cf\.?|e\.g\.?|i\.e\.?|also|compare)(?:\s+also)?\s*,?\s*)+""",
        RegexOption.IGNORE_CASE,
    )
    private val word = Regex("""[\p{L}\p{N}]+(?:['’\-][\p{L}\p{N}]+)*""")
    private val lineBreakHyphen = Regex("""-\s*\r?\n\s*""")
    private val whitespace = Regex("""\s+""")
    private val ignoredAuthorTokens = setOf(
        "et", "al", "and", "the", "in", "of", "for", "on", "see", "cf",
        "figure", "fig", "table", "section", "eq", "also", "a", "an",
        "p", "pp", "page", "pages",
    )

    fun findNumericCitations(
        text: String,
        references: List<PaperReferenceEntity>,
    ): List<AuthorYearCitationMatch> {
        val knownNumbers = references.mapNotNull { it.citationNumber }.toSet()
        if (knownNumbers.isEmpty()) return emptyList()
        val markerRegex = Regex("""\[([0-9][0-9,\s\-–]*)]""")
        val results = ArrayList<AuthorYearCitationMatch>()
        val seen = HashSet<String>()
        markerRegex.findAll(text).forEach { match ->
            val numbers = Regex("""\d+""")
                .findAll(match.groupValues[1])
                .mapNotNull { it.value.toIntOrNull() }
                .filter { it in knownNumbers }
                .distinct()
                .toList()
            if (numbers.isEmpty()) return@forEach
            val resolved = numbers.mapNotNull { number ->
                references.firstOrNull { it.citationNumber == number }
            }.distinctBy { it.id }
            if (resolved.isEmpty()) return@forEach
            val marker = match.value
            val label = marker.replace(whitespace, " ").trim()
            val key = "$marker|${resolved.joinToString(",") { it.id.toString() }}"
            if (seen.add(key)) {
                results += AuthorYearCitationMatch(
                    label = label,
                    marker = marker,
                    references = resolved,
                )
            }
        }
        return results
    }

    fun findAuthorYearCitations(
        text: String,
        references: List<PaperReferenceEntity>,
    ): List<AuthorYearCitationMatch> {
        if (text.isBlank() || references.isEmpty()) return emptyList()
        val index = references.map(::referenceKey)
        val results = ArrayList<AuthorYearCitationMatch>()
        val seen = HashSet<String>()

        parenthetical.findAll(text).forEach { match ->
            val content = match.groupValues[1]
            val matched = LinkedHashSet<PaperReferenceEntity>()
            var label: String? = null
            content.split(';').forEach { part ->
                val parsed = parseAuthorYearPart(part) ?: return@forEach
                val resolved = parsed.years.flatMap { year ->
                    matchReferences(index, parsed.tokens, year)
                }
                if (resolved.isNotEmpty()) {
                    matched += resolved
                    label = label ?: part.trim()
                }
            }
            if (matched.isNotEmpty()) {
                val marker = match.value
                val groupLabel = (label ?: marker).replace(whitespace, " ").trim()
                val key = "$marker|${matched.joinToString(",") { it.id.toString() }}"
                if (seen.add(key)) {
                    results += AuthorYearCitationMatch(
                        label = groupLabel,
                        marker = marker,
                        references = matched.sortedBy { it.orderIndex }.distinctBy { it.id },
                    )
                }
            }
        }

        narrative.findAll(text).forEach { match ->
            val authorText = match.groupValues[1]
            val content = match.groupValues[2]
            val tokens = citationAuthorTokens(authorText)
            if (tokens.isEmpty()) return@forEach
            val years = parseYearSequence(content)
            if (years.isEmpty()) return@forEach
            val matched = years
                .flatMap { year -> matchReferences(index, tokens, year) }
                .distinctBy { it.id }
                .sortedBy { it.orderIndex }
            if (matched.isNotEmpty()) {
                val marker = match.value
                val label = marker.replace(whitespace, " ").trim()
                val key = "$marker|${matched.joinToString(",") { it.id.toString() }}"
                if (seen.add(key)) {
                    results += AuthorYearCitationMatch(
                        label = label,
                        marker = marker,
                        references = matched,
                    )
                }
            }
        }
        return results
    }

    private fun parseAuthorYearPart(part: String): ParsedCitation? {
        val yearMatch = yearInText.find(part) ?: return null
        val authorText = part.substring(0, yearMatch.range.first)
            .replace(leadingCitationPrefix, "")
        val tokens = citationAuthorTokens(authorText)
        if (tokens.isEmpty()) return null
        val tail = part.substring(yearMatch.range.first)
        val years = parseYearSequence(tail)
        if (years.isEmpty()) return null
        return ParsedCitation(tokens, years)
    }

    internal fun parseYearSequence(value: String): List<CitationYear> {
        val years = ArrayList<CitationYear>()
        var previousYear: Int? = null
        for (rawSegment in value.split(',')) {
            val token = rawSegment.trim().trim('(', ')', '.', ';', ':', ']', '[')
            if (token.isEmpty()) continue
            if (suffixLetter.matches(token) && previousYear != null) {
                years += CitationYear(previousYear, token[0].lowercaseChar())
                continue
            }
            val yearMatch = fullYearPrefix.find(token) ?: break
            val yearToken = yearMatch.value
            val year = yearToken.take(4).toIntOrNull() ?: break
            val suffix = yearToken.getOrNull(4)?.lowercaseChar()
            years += CitationYear(year, suffix)
            previousYear = year
            if (yearMatch.range.last != token.lastIndex) break
        }
        return years
    }

    private fun referenceKey(reference: PaperReferenceEntity): ReferenceYearKey {
        val raw = reference.rawText
        val withoutMarker = raw.replace(trailingMarker, "")
        val parsedYear = findReferenceYear(withoutMarker)
        val yearMatch = if (parsedYear != null) {
            Regex("""(?<!\d)$parsedYear([a-z])?(?!\d)""", RegexOption.IGNORE_CASE).find(withoutMarker)
        } else null
        val suffix = yearMatch?.groupValues?.getOrNull(1)?.lowercase()?.firstOrNull()
        val authorLimit = yearMatch?.range?.first ?: withoutMarker.length
        val authorRaw = withoutMarker.substring(0, authorLimit)
        val firstAuthor = firstAuthorSegment(authorRaw)
        return ReferenceYearKey(
            reference = reference,
            normalizedText = normalizeCitation(raw),
            authorNormalized = normalizeCitation(authorRaw),
            primaryAuthorTokens = tokenize(normalizeCitation(firstAuthor)).toSet(),
            year = reference.year ?: parsedYear,
            suffix = suffix,
        )
    }

    private fun firstAuthorSegment(authorText: String): String {
        val trimmed = authorText.trim()
        val comma = trimmed.indexOf(',').takeIf { it > 0 } ?: Int.MAX_VALUE
        val andMatch = Regex("""\s+(?:and|&)\s+""").find(trimmed)
        val end = minOf(comma, andMatch?.range?.first ?: Int.MAX_VALUE)
        val result = if (end == Int.MAX_VALUE) trimmed else trimmed.substring(0, end)
        return result.trim()
    }

    private fun matchReferences(
        index: List<ReferenceYearKey>,
        tokens: List<String>,
        year: CitationYear,
    ): List<PaperReferenceEntity> {
        val byYear = index.filter { it.year == year.year }
        if (byYear.isEmpty()) return emptyList()
        val yearPool = if (year.suffix != null) {
            byYear.filter { it.suffix == year.suffix }.ifEmpty { byYear }
        } else {
            byYear
        }
        return yearPool.filter { key ->
            if (key.authorNormalized.isBlank()) return@filter false
            val allAuthorsPresent = tokens.all { token ->
                containsToken(key.authorNormalized, token)
            }
            val primaryAuthorMatches = tokens.any { it in key.primaryAuthorTokens }
            allAuthorsPresent && primaryAuthorMatches
        }.map { it.reference }
            .distinctBy { it.id }
            .sortedBy { it.orderIndex }
    }

    private fun containsToken(haystack: String, token: String): Boolean {
        if (token.isEmpty()) return false
        var from = 0
        while (true) {
            val index = haystack.indexOf(token, from)
            if (index < 0) return false
            val end = index + token.length
            val beforeOk = index == 0 || !haystack[index - 1].isLetterOrDigit()
            val afterOk = end == haystack.length || !haystack[end].isLetterOrDigit()
            if (beforeOk && afterOk) return true
            from = index + 1
        }
    }

    private fun tokenize(value: String): List<String> =
        word.findAll(value).map { it.value }.distinct().toList()

    internal fun citationAuthorTokens(authorText: String): List<String> {
        val cleaned = lineBreakHyphen.replace(authorText) { match ->
            val next = authorText.getOrNull(match.range.last + 1)
            if (next?.isUpperCase() == true) "-" else ""
        }
        return Regex("""\b[A-Z][\p{L}'’\-]{1,}\b""")
            .findAll(cleaned)
            .map { normalizeCitation(it.value) }
            .filter { it.length >= 2 && it !in ignoredAuthorTokens }
            .distinct()
            .toList()
    }

    private data class ParsedCitation(
        val tokens: List<String>,
        val years: List<CitationYear>,
    )

    private data class ReferenceYearKey(
        val reference: PaperReferenceEntity,
        val normalizedText: String,
        val authorNormalized: String,
        val primaryAuthorTokens: Set<String>,
        val year: Int?,
        val suffix: Char?,
    )
}

internal fun normalizeCitation(value: String): String =
    Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace(Regex("""\p{M}+"""), "")
        .lowercase(Locale.ROOT)

internal class CitationTextMatcher(
    private val chars: List<PdfChar>,
) {
    private val normalized = StringBuilder()
    private val owners = ArrayList<Int>()

    init {
        var lastLine = Int.MIN_VALUE
        chars.forEachIndexed { index, char ->
            if (lastLine != Int.MIN_VALUE && char.lineIndex != lastLine) {
                appendSpace(index)
            }
            lastLine = char.lineIndex
            val text = normalizeCitation(char.text)
            text.forEach { value ->
                if (value.isWhitespace()) {
                    appendSpace(index)
                } else {
                    normalized.append(value)
                    owners += index
                }
            }
        }
    }

    fun rects(query: String): List<PdfNormalizedRect> {
        val needle = normalizeCitation(query).replace(Regex("""\s+"""), " ").trim()
        if (needle.isEmpty() || chars.isEmpty()) return emptyList()
        val haystack = normalized.toString()
        var from = 0
        while (true) {
            val start = haystack.indexOf(needle, from)
            if (start < 0) break
            val end = start + needle.length - 1
            if (end < owners.size) {
                val selected = owners.subList(start, end + 1)
                    .mapNotNull { chars.getOrNull(it) }
                    .distinctBy { it.charIndex }
                val rects = selected.groupBy { it.lineIndex }.values.mapNotNull { line ->
                    val x0 = line.minOf { it.rect.x0 }
                    val y0 = line.minOf { it.rect.y0 }
                    val x1 = line.maxOf { it.rect.x1 }
                    val y1 = line.maxOf { it.rect.y1 }
                    if (x1 <= x0 || y1 <= y0) null else PdfNormalizedRect(x0, y0, x1, y1)
                }
                if (rects.isNotEmpty()) return rects
            }
            from = start + 1
        }
        return emptyList()
    }

    private fun appendSpace(owner: Int) {
        if (normalized.isNotEmpty() && normalized.last() != ' ') {
            normalized.append(' ')
            owners += owner.coerceIn(chars.indices)
        }
    }
}
