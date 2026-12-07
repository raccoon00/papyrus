package io.github.raccoon00.papyrus.metadata

import android.util.Log
import io.github.raccoon00.papyrus.core.db.MetadataStatus
import io.github.raccoon00.papyrus.core.settings.SettingsRepository
import io.github.raccoon00.papyrus.core.util.buildSearchText
import io.github.raccoon00.papyrus.core.util.collapseWhitespace
import io.github.raccoon00.papyrus.core.util.normalizedTitleKey
import io.github.raccoon00.papyrus.metadata.MetadataTitleSelector
import io.github.raccoon00.papyrus.core.util.normalizeAuthorName
import io.github.raccoon00.papyrus.core.util.looksLikeBadTitle
import io.github.raccoon00.papyrus.data.DiscoveryLogger
import io.github.raccoon00.papyrus.data.PaperRepository
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

sealed interface EnrichmentOutcome {
    data object Success : EnrichmentOutcome
    data object Retry : EnrichmentOutcome
    data class PermanentFailure(val message: String) : EnrichmentOutcome
}

@Singleton
class MetadataEnricher @Inject constructor(
    private val repository: PaperRepository,
    private val settings: SettingsRepository,
    private val api: MetadataApi,
    private val logger: DiscoveryLogger,
) {
    suspend fun enrich(paperId: Long): EnrichmentOutcome {
        val paper = repository.getPaper(paperId) ?: return EnrichmentOutcome.PermanentFailure("Paper not found")
        repository.setMetadataStatus(paperId, MetadataStatus.ENRICHING, null)
        if (!settings.settings.first().onlineMetadata) {
            repository.setMetadataStatus(paperId, MetadataStatus.LOCAL, null)
            return EnrichmentOutcome.Success
        }

        val sources = LinkedHashMap<String, EnrichedMetadata>()
        val errors = ArrayList<String>()
        var successful = false

        suspend fun record(source: String, block: suspend () -> EnrichedMetadata?) {
            try {
                val value = block()
                if (value != null) {
                    successful = true
                    sources[source] = value
                }
            } catch (t: Throwable) {
                errors += "$source: ${t.message ?: t.javaClass.simpleName}"
                Log.w(TAG, "Metadata source $source failed for paper $paperId", t)
            }
        }

        val arxivId = paper.arxivId
        val doi = paper.doi
        if (arxivId != null) {
            try {
                val value = api.lookupArxiv(arxivId)
                if (value != null) {
                    successful = true
                    sources["arxiv"] = value
                }
            } catch (t: Throwable) {
                errors += "arxiv: ${t.message ?: t.javaClass.simpleName}"
            }
        }
        if (doi != null) {
            record("crossref") { api.lookupCrossrefByDoi(doi) }
        } else {
            val query = buildString {
                append(paper.title)
                paper.authors.firstOrNull()?.let { append(' '); append(it) }
            }
            record("crossref") { api.searchCrossref(query) }
        }
        record("openalex") {
            api.lookupOpenAlex(
                doi = doi ?: sources["crossref"]?.doi ?: sources["arxiv"]?.doi,
                query = paper.title,
            )
        }

        if (!successful) {
            if (errors.isEmpty()) {
                repository.setMetadataStatus(paperId, MetadataStatus.LOCAL, null)
                logger.log(
                    event = DiscoveryLogger.EVENT_METADATA,
                    message = "paper=$paperId not indexed by online sources; keeping local metadata",
                    paperId = paperId,
                )
                return EnrichmentOutcome.Success
            }
            val message = errors.joinToString("; ")
            repository.setMetadataStatus(paperId, MetadataStatus.FAILED, message)
            logger.log(
                event = DiscoveryLogger.EVENT_METADATA,
                message = "paper=$paperId failed: $message",
                paperId = paperId,
            )
            return EnrichmentOutcome.Retry
        }

        val ordered = sources.values.toList()
        val sourceTitles = sources.mapNotNull { (source, metadata) ->
            metadata.title?.collapseWhitespace()?.takeIf { it.isNotBlank() }?.let { source to it }
        }.toMap()
        val trustedSources = buildSet {
            if (arxivId != null && sourceTitles.containsKey("arxiv")) add("arxiv")
            if (doi != null && sourceTitles.containsKey("crossref")) add("crossref")
        }
        val title = if (paper.title.looksLikeBadTitle()) {
            sourceTitles.values.firstOrNull() ?: paper.title
        } else {
            MetadataTitleSelector.select(
                localTitle = paper.title,
                sourceTitles = sourceTitles,
                trustedSources = trustedSources,
                similarity = api::titleSimilarity,
            )
        }
        val authors = ordered.flatMap { it.authors }
            .map { it.normalizeAuthorName() }
            .distinctBy { it.lowercase(Locale.ROOT) }
            .ifEmpty { paper.authors.map { it.normalizeAuthorName() } }
            .take(40)
        val keywords = (paper.keywords + ordered.flatMap { it.keywords })
            .distinctBy { it.lowercase(Locale.ROOT) }
            .take(12)
        val abstract = paper.abstractText ?: ordered.firstNotNullOfOrNull { it.abstractText }
        val newDoi = paper.doi ?: ordered.firstNotNullOfOrNull { it.doi }
        val newArxivId = paper.arxivId ?: ordered.firstNotNullOfOrNull { it.arxivId }
        val sourceNames = sources.keys.joinToString(",")
        val updated = paper.copy(
            title = title,
            normalizedTitle = title.normalizedTitleKey(),
            authors = authors,
            keywords = keywords,
            abstractText = abstract,
            doi = newDoi,
            arxivId = newArxivId,
            metadataSource = if (sources.isEmpty()) "local" else "local+$sourceNames",
            metadataStatus = MetadataStatus.ENRICHED,
            enrichmentError = null,
            updatedAt = System.currentTimeMillis(),
            searchText = buildSearchText(title, authors, keywords, newDoi, newArxivId),
        )
        repository.updatePaper(updated)
        logger.log(
            event = DiscoveryLogger.EVENT_METADATA,
            message = "paper=$paperId sources=$sourceNames title=$title errors=${errors.joinToString("|")}",
            paperId = paperId,
        )
        return EnrichmentOutcome.Success
    }

    companion object {
        private const val TAG = "PapyrusMetadata"
    }
}
