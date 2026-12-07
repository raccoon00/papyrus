package io.github.raccoon00.papyrus.metadata

import io.github.raccoon00.papyrus.core.util.normalizedTitleKey

object MetadataTitleSelector {
    /**
     * Trusted identifier sources (arXiv/DOI) may correct a bad local title even when the strings
     * look very different (for example a journal cover page). Title-search sources still need a
     * similarity check so a wrong search result cannot replace a correct local title.
     */
    fun select(
        localTitle: String,
        sourceTitles: Map<String, String>,
        trustedSources: Set<String>,
        similarity: (String, String) -> Double,
    ): String {
        sourceTitles.forEach { (source, title) ->
            if (source in trustedSources && title.isNotBlank()) return title
        }
        val localKey = localTitle.normalizedTitleKey()
        return sourceTitles.values.firstOrNull { candidate ->
            candidate.isNotBlank() &&
                similarity(localKey, candidate.normalizedTitleKey()) >= 0.5
        } ?: localTitle
    }
}
