package io.github.raccoon00.papyrus.discovery

import io.github.raccoon00.papyrus.core.util.collapseWhitespace
import io.github.raccoon00.papyrus.core.util.splitKeywordText
import java.util.Locale

object MetadataParsers {
    private val arxivRegex = Regex(
        """(?i)\barxiv\s*:\s*(\d{4}\.\d{4,5})(v\d+)?""",
    )
    private val arxivBareRegex = Regex("""(?i)\b(\d{4}\.\d{4,5})(v\d+)?\b""")
    private val doiRegex = Regex("""(?i)\b(10\.\d{4,9}/[^\s"'<>]+)""")
    private val abstractRegex = Regex(
        """(?is)\babstract\b\s*[—\-:.]?\s*(.{40,1400}?)(?=\b(?:index terms|keywords|ccs concepts|1\.?\s+introduction|introduction)\b)""",
    )
    private val keywordsMarkerRegex = Regex(
        """(?im)(?:index terms|keywords)\s*[—\-:]\s*""",
    )

    fun extractArxivId(text: String, fileName: String, metadata: List<String?> = emptyList()): String? {
        val haystacks = buildList {
            add(text)
            add(fileName)
            metadata.filterNotNull().forEach(::add)
        }
        for (haystack in haystacks) {
            arxivRegex.find(haystack)?.let { return it.groupValues[1] }
            val bare = arxivBareRegex.find(haystack)
            if (bare != null && (fileName.contains(bare.value) || haystack.contains("arxiv", ignoreCase = true))) {
                return bare.groupValues[1]
            }
        }
        return null
    }

    fun extractArxivIdFromReference(text: String): String? {
        arxivRegex.find(text)?.let { return it.groupValues[1] }
        Regex("""(?i)arxiv\.org/(?:abs|pdf)/(\d{4}\.\d{4,5})""")
            .find(text)?.let { return it.groupValues[1] }
        return null
    }

    fun extractDoi(text: String, metadata: List<String?> = emptyList()): String? {
        val haystacks = listOf(text) + metadata.filterNotNull()
        for (haystack in haystacks) {
            doiRegex.find(haystack)?.let { match ->
                return match.groupValues[1].trimEnd('.', ',', ';', ')', ']', '}')
            }
        }
        return null
    }

    fun extractAbstract(text: String): String? =
        abstractRegex.find(text)?.groupValues?.getOrNull(1)
            ?.collapseWhitespace()
            ?.take(1200)

    fun extractKeywords(text: String, metadataKeywords: List<String>): List<String> {
        val result = LinkedHashMap<String, String>()
        metadataKeywords.forEach { keyword ->
            splitKeywordText(keyword).forEach { result.putIfAbsent(it.lowercase(Locale.ROOT), it) }
        }
        val marker = keywordsMarkerRegex.find(text)
        if (marker != null) {
            val start = marker.range.last + 1
            val tail = text.substring(start, minOf(text.length, start + 600))
            val stop = Regex(
                """(?i)(\n\s*\n|\bI\.?\s+I?NTRODUCTION\b|\bIntroduction\b|\.\s+[A-Z][a-z]+)""",
            ).find(tail)
            val raw = tail.substring(0, stop?.range?.first ?: tail.length)
                .replace(Regex("""\s+"""), " ")
                .trim()
            splitKeywordText(raw).forEach { keyword ->
                val cleaned = keyword.trim().trimEnd('.', ' ')
                if (cleaned.length in 2..60) {
                    result.putIfAbsent(cleaned.lowercase(Locale.ROOT), cleaned)
                }
            }
        }
        return result.values.take(12)
    }
}
