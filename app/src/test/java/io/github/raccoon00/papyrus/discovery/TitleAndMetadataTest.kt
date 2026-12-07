package io.github.raccoon00.papyrus.discovery

import com.google.common.truth.Truth.assertThat
import io.github.raccoon00.papyrus.core.util.splitAuthorText
import io.github.raccoon00.papyrus.core.util.splitKeywordText
import io.github.raccoon00.papyrus.pdf.PdfLine
import org.junit.Test

class TitleAndMetadataTest {
    @Test
    fun authorRolesAreRemoved() {
        val authors = splitAuthorText(
            "Yuheng Bu, Student Member, IEEE, Shaofeng Zou, Member, IEEE, " +
                "and Venugopal V. Veeravalli, Fellow, IEEE",
        )
        assertThat(authors).containsExactly(
            "Yuheng Bu",
            "Shaofeng Zou",
            "Venugopal V. Veeravalli",
        )
    }

    @Test
    fun authorNameIsNormalizedFromLastNameFirst() {
        val authors = splitAuthorText("Hwang, Sukjun; Wang, Brandon; Gu, Albert")
        assertThat(authors).containsExactly("Sukjun Hwang", "Brandon Wang", "Albert Gu")
    }

    @Test
    fun abstractTextIsNotTreatedAsAuthor() {
        val lines = listOf(
            line("Dynamic Chunking for End-to-End Hierarchical Sequence Modeling", 24f, 100f),
            line("Sukjun Hwang, Brandon Wang", 13f, 150f),
            line("Albert Gu", 13f, 170f),
            line("Abstract", 11f, 210f),
            line("where P and Q are supported on a common alphabet set", 9f, 150f),
        )
        val result = TitleExtractor.extract(
            metadataTitle = null,
            metadataAuthors = emptyList(),
            lines = lines,
            firstPageText = "Dynamic Chunking...\nSukjun Hwang, Brandon Wang\nAlbert Gu\nAbstract\n...",
            fileName = "2507.07955v2.pdf",
        )
        assertThat(result.title).isEqualTo("Dynamic Chunking for End-to-End Hierarchical Sequence Modeling")
        assertThat(result.authors).containsExactly("Sukjun Hwang", "Brandon Wang", "Albert Gu")
    }

    @Test
    fun titleAndAuthorsPreferGoodMetadata() {
        val result = TitleExtractor.extract(
            metadataTitle = "Known Title",
            metadataAuthors = listOf("Alice Example", "Bob Example"),
            lines = emptyList(),
            firstPageText = "Known Title\nAlice Example, Bob Example",
            fileName = "paper.pdf",
        )
        assertThat(result.title).isEqualTo("Known Title")
        assertThat(result.authors).containsExactly("Alice Example", "Bob Example")
        assertThat(result.titleFromMetadata).isTrue()
    }

    @Test
    fun referenceArxivExtractionDoesNotUseContainingFileName() {
        assertThat(
            MetadataParsers.extractArxivIdFromReference(
                "S. Yao et al. Tree of Thoughts. arXiv:2305.10601, 2023.",
            ),
        ).isEqualTo("2305.10601")
        assertThat(
            MetadataParsers.extractArxivIdFromReference(
                "A reference with no identifier at all.",
            ),
        ).isNull()
    }

    @Test
    fun arxivAndDoiAreExtracted() {
        val text = "arXiv:1504.02382v2 [stat.ME] 12 Apr 2015\nhttps://doi.org/10.1000/xyz.123."
        assertThat(MetadataParsers.extractArxivId(text, "1504.02382v2.pdf")).isEqualTo("1504.02382")
        assertThat(MetadataParsers.extractDoi(text)).isEqualTo("10.1000/xyz.123")
    }

    @Test
    fun wrappedKeywordsAreJoined() {
        val text = "Abstract\nSomething.\nIndex Terms—bootstrap, bag of little bootstraps, fast and robust bootstrap, " +
            "big data, robust estimation, distributed computation. I. INTRODUCTION\nThe paper..."
        val keywords = MetadataParsers.extractKeywords(text, emptyList())
        assertThat(keywords).contains("bag of little bootstraps")
        assertThat(keywords).contains("distributed computation")
        assertThat(keywords).doesNotContain("fast and")
    }

    @Test
    fun hyphenatedKeywordBreakIsRepaired() {
        assertThat(splitKeywordText("distributed com- putation, graph learning"))
            .containsExactly("distributed computation", "graph learning")
    }

    private fun line(text: String, size: Float, y: Float) = PdfLine(
        text = text,
        fontSize = size,
        fontName = "Test",
        x0 = 50f,
        y0 = y,
        x1 = 550f,
        y1 = y + size,
        pageHeight = 792f,
    )
}
