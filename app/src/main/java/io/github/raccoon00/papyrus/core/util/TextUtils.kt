package io.github.raccoon00.papyrus.core.util

import java.text.Normalizer
import java.util.Locale

private val whitespace = Regex("\\s+")
private val nonWord = Regex("[^\\p{L}\\p{N}]+")

fun String.collapseWhitespace(): String = replace(whitespace, " ").trim()

fun String.normalizeForSearch(): String =
    Normalizer.normalize(lowercase(Locale.ROOT), Normalizer.Form.NFKD)
        .replace(Regex("\\p{M}+"), "")
        .replace(whitespace, " ")
        .trim()

fun String.normalizedTitleKey(): String =
    Normalizer.normalize(lowercase(Locale.ROOT), Normalizer.Form.NFKD)
        .replace(Regex("\\p{M}+"), "")
        .replace(nonWord, " ")
        .replace(whitespace, " ")
        .trim()

fun String.looksLikeBadTitle(): Boolean {
    val value = collapseWhitespace()
    if (value.length < 3) return true
    val lower = value.lowercase(Locale.ROOT)
    return lower in setOf("untitled", "document", "pdf", "title") ||
        lower.startsWith("microsoft word -") ||
        lower.startsWith("untitled-") ||
        lower.endsWith(".pdf")
}

fun String.cleanAuthorName(): String {
    var value = collapseWhitespace()
    value = value.replace(Regex("^[\\d\\s,;*†‡]+"), "")
    value = value.replace(Regex("[\\d\\s,;*†‡]+$"), "")
    value = value.replace(Regex("\\s*\\d+\\s*$"), "")
    return value.trim()
}

private val authorRoleWords = setOf(
    "member", "senior member", "student member", "fellow", "ieee", "acm",
    "ph.d.", "phd", "professor", "prof.", "dr.", "mr.", "mrs.", "ms.",
    "and", "et al.", "et al", "editor", "guest editor",
)
private val authorSentenceWords = setOf(
    "where", "the", "this", "that", "these", "those", "paper", "we", "our",
    "are", "is", "was", "were", "supported", "support", "common", "alphabet",
    "set", "problem", "abstract", "introduction", "results", "shown", "between",
    "distribution", "distributions", "data", "points", "appearing", "each",
    "sample", "sampling", "for", "with", "from", "using", "based", "which",
)

fun splitAuthorText(raw: String?): List<String> {
    if (raw.isNullOrBlank()) return emptyList()
    val normalized = raw.replace('\n', ' ').replace('\r', ' ').collapseWhitespace()
    val strongSeparators = normalized.contains(';') || normalized.contains('·')
    val pieces = (if (strongSeparators) {
        normalized.split(';', '·')
    } else {
        normalized.split(',')
    }).flatMap { it.split(Regex("""\s+and\s+""", RegexOption.IGNORE_CASE)) }
    return pieces
        .map { it.cleanAuthorName().normalizeAuthorName() }
        .map { it.removePrefix("and ").trim() }
        .filter { it.length in 2..90 }
        .filterNot { it.contains("@") }
        .filterNot { it.any { ch -> ch in "[]{}<>=\\|/&+@" } }
        .filterNot { it.any { ch -> ch.isDigit() } }
        .filterNot { authorRoleWords.contains(it.lowercase(Locale.ROOT).trim()) }
        .filterNot { value ->
            val words = value.lowercase(Locale.ROOT).split(Regex("""\s+"""))
            words.any { it in authorSentenceWords } &&
                (words.size >= 3 || value.length > 35)
        }
        .filterNot { it.split(Regex("""\s+""")).size > 7 }
        .distinctBy { it.lowercase(Locale.ROOT) }
        .take(40)
}

fun splitKeywordText(raw: String?): List<String> {
    if (raw.isNullOrBlank()) return emptyList()
    return raw.replace(Regex("""(?<=\w)-\s+(?=\w)"""), "")
        .split(';', ',', '·', '|')
        .map { it.collapseWhitespace().trim('.', ' ', '—', '-') }
        .filter { it.length in 2..60 }
        .distinctBy { it.lowercase(Locale.ROOT) }
}

fun String.normalizeAuthorName(): String {
    val value = collapseWhitespace()
    val comma = value.indexOf(',')
    if (comma > 0 && comma < value.lastIndex) {
        val left = value.substring(0, comma).trim()
        val right = value.substring(comma + 1).trim()
        val rightParts = right.split(Regex("""\s+"""))
        if (left.split(Regex("""\s+""")).size <= 3 && rightParts.size in 1..3 &&
            rightParts.none { it.lowercase(Locale.ROOT) in setOf("jr", "jr.", "sr", "sr.", "iii", "iv") }
        ) {
            return "$right $left".collapseWhitespace()
        }
    }
    return value
}

fun buildSearchText(
    title: String,
    authors: List<String>,
    keywords: List<String>,
    doi: String?,
    arxivId: String?,
): String = buildString {
    append(title)
    append(' ')
    append(authors.joinToString(" "))
    append(' ')
    append(keywords.joinToString(" "))
    if (!doi.isNullOrBlank()) {
        append(' ')
        append(doi)
    }
    if (!arxivId.isNullOrBlank()) {
        append(' ')
        append(arxivId)
    }
}.normalizeForSearch()

fun formatFileSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}
