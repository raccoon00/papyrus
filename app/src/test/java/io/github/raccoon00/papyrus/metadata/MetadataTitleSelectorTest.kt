package io.github.raccoon00.papyrus.metadata

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MetadataTitleSelectorTest {
    @Test
    fun trustedDoiTitleOverridesJournalCoverTitle() {
        val title = MetadataTitleSelector.select(
            localTitle = "The American Statistician",
            sourceTitles = mapOf("crossref" to "Searching for the Right Sample Size"),
            trustedSources = setOf("crossref"),
            similarity = { _, _ -> 0.1 },
        )
        assertThat(title).isEqualTo("Searching for the Right Sample Size")
    }

    @Test
    fun titleSearchResultStillNeedsSimilarity() {
        val title = MetadataTitleSelector.select(
            localTitle = "Multi-View Risk Classification for Customer Due Diligence",
            sourceTitles = mapOf("openalex" to "Customer Due Diligence in the FinTech Era: A Bibliometric Analysis"),
            trustedSources = emptySet(),
            similarity = { _, _ -> 0.2 },
        )
        assertThat(title).isEqualTo("Multi-View Risk Classification for Customer Due Diligence")
    }

    @Test
    fun similarTitleSearchResultIsAccepted() {
        val title = MetadataTitleSelector.select(
            localTitle = "A title with a small typo",
            sourceTitles = mapOf("crossref" to "A title with a small typo corrected"),
            trustedSources = emptySet(),
            similarity = { _, _ -> 0.8 },
        )
        assertThat(title).isEqualTo("A title with a small typo corrected")
    }
}
