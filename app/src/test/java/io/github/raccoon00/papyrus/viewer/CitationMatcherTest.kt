package io.github.raccoon00.papyrus.viewer

import com.google.common.truth.Truth.assertThat
import io.github.raccoon00.papyrus.core.db.PaperReferenceEntity
import io.github.raccoon00.papyrus.pdf.PdfChar
import io.github.raccoon00.papyrus.pdf.PdfNormalizedRect
import io.github.raccoon00.papyrus.pdf.PdfQuad
import org.junit.Test

class CitationMatcherTest {
    private val references = listOf(
        reference(
            id = 1,
            order = 0,
            raw = "Morten H. Christiansen and Nick Chater. 2015. The now-or-never bottleneck: " +
                "A fundamental constraint on language. Behavioral and Brain Sciences, 39.",
        ),
        reference(
            id = 2,
            order = 1,
            raw = "Morten H. Christiansen and Nick Chater. 2016. Language as Shaped by the Brain, " +
                "page 19-65. The MIT Press.",
        ),
        reference(
            id = 3,
            order = 2,
            raw = "Simon Kirby, Hannah Cornish, and Kenny Smith. 2008. Cumulative cultural " +
                "evolution in the laboratory. PNAS, 105(31):10681-10686.",
        ),
        reference(
            id = 4,
            order = 3,
            raw = "Simon Kirby, Tom Griffiths, and Kenny Smith. 2014. Iterated learning and the " +
                "evolution of language. Current Opinion in Neurobiology, 28:108-114.",
        ),
        reference(
            id = 5,
            order = 4,
            raw = "Elvis Dohmatob, Yunzhen Feng, and Julia Kempe. 2024a. Model collapse " +
                "demystified: The case of regression. NeurIPS 2024.",
        ),
        reference(
            id = 6,
            order = 5,
            raw = "Elvis Dohmatob, Yunzhen Feng, Pu Yang, Francois Charton, and Julia Kempe. " +
                "2024b. A tale of tails: Model collapse as a change of scaling laws. ICML 2024.",
        ),
        reference(
            id = 7,
            order = 6,
            raw = "Elvis Dohmatob, Yunzhen Feng, Arjun Subramonian, and Julia Kempe. 2025. " +
                "Strong model collapse. ICLR 2025.",
        ),
        reference(
            id = 8,
            order = 7,
            raw = "Ilia Shumailov, Zakhar Shumaylov, Yiren Zhao, Nicolas Papernot, and Ross Anderson. " +
                "2024. AI models collapse when trained on recursively generated data. Nature.",
        ),
        reference(
            id = 9,
            order = 8,
            raw = "Sina Alemohammad, Josue Casco-Rodriguez, Lorenzo Luzi, and Richard G. Baraniuk. " +
                "2024. Self-consuming generative models go MAD. ICLR 2024.",
        ),
        reference(
            id = 10,
            order = 9,
            raw = "Thomas L. Griffiths and Michael L. Kalish. 2007. Language evolution by iterated " +
                "learning with Bayesian agents. Cognitive Science, 31(3):441-480.",
        ),
        reference(
            id = 11,
            order = 10,
            raw = "Xinyi Ren, Yifan Wu, and Others. 2024. Iterated learning in LLMs.",
        ),
    )

    @Test
    fun matchesAllYearsInRepeatedYearParenthetical() {
        val matches = CitationMatcher.findAuthorYearCitations(
            "Transmitted (Christiansen and Chater, 2016, 2015).",
            references,
        )
        assertThat(matches).hasSize(1)
        assertThat(matches.single().references.map { it.id }).containsExactly(1L, 2L).inOrder()
    }

    @Test
    fun matchesMultipleYearsWithEtAl() {
        val matches = CitationMatcher.findAuthorYearCitations(
            "Structure (Kirby et al., 2008, 2014).",
            references,
        )
        assertThat(matches).hasSize(1)
        assertThat(matches.single().references.map { it.id }).containsExactly(3L, 4L).inOrder()
    }

    @Test
    fun parsesSuffixLetterShorthandInYearList() {
        val matches = CitationMatcher.findAuthorYearCitations(
            "Estimators (Dohmatob et al., 2024b,a, 2025).",
            references,
        )
        assertThat(matches).hasSize(1)
        assertThat(matches.single().references.map { it.id }).containsExactly(5L, 6L, 7L).inOrder()
    }

    @Test
    fun matchesNarrativeEtAlCitation() {
        val matches = CitationMatcher.findAuthorYearCitations(
            "Shumailov et al. (2024) argued. Ren et al. (2024) proved.",
            references,
        )
        assertThat(matches).hasSize(2)
        assertThat(matches[0].references.map { it.id }).containsExactly(8L)
        assertThat(matches[1].references.map { it.id }).containsExactly(11L)
    }

    @Test
    fun matchesMultiAuthorParentheticalAndNarrative() {
        val parenthetical = CitationMatcher.findAuthorYearCitations(
            "Language evolution (Griffiths and Kalish, 2007).",
            references,
        )
        assertThat(parenthetical.single().references.map { it.id }).containsExactly(10L)

        val semicolon = CitationMatcher.findAuthorYearCitations(
            "(Shumailov et al., 2024; Alemohammad et al., 2024)",
            references,
        )
        assertThat(semicolon.single().references.map { it.id }).containsExactly(8L, 9L).inOrder()
    }

    @Test
    fun doesNotMatchUnrelatedNumbersOrWords() {
        val matches = CitationMatcher.findAuthorYearCitations(
            "Noise (p = 0.72) and a padding (2024) and Current (2024).",
            references,
        )
        assertThat(matches).isEmpty()
    }


    @Test
    fun matchesNumberedCitationsIncludingClusters() {
        val numbered = listOf(
            reference(id = 1, order = 0, raw = "[1] A. Author. Paper one. 2020.").copy(citationNumber = 1),
            reference(id = 2, order = 1, raw = "[2] B. Author. Paper two. 2021.").copy(citationNumber = 2),
            reference(id = 3, order = 2, raw = "[3] C. Author. Paper three. 2022.").copy(citationNumber = 3),
        )
        val matches = CitationMatcher.findNumericCitations("Text [1] and [2, 3].", numbered)
        assertThat(matches).hasSize(2)
        assertThat(matches[0].references.map { it.id }).containsExactly(1L)
        assertThat(matches[1].references.map { it.id }).containsExactly(2L, 3L).inOrder()
    }

    @Test
    fun matchesAuthorNameSplitAcrossLineWithHyphen() {
        val matches = CitationMatcher.findAuthorYearCitations(
            "Prior work (Ma-\nhowald et al., 2023; Dohma-\ntob et al., 2024b,a, 2025).",
            references,
        )
        assertThat(matches).hasSize(1)
        assertThat(matches.single().references.map { it.id }).containsExactly(5L, 6L, 7L).inOrder()
    }

    @Test
    fun matchesCitationWithTrailingWordsAfterYear() {
        val matches = CitationMatcher.findAuthorYearCitations(
            "The match (R2 = 0.94 against the Griffiths and Kalish, 2007 curve) suggests.",
            references,
        )
        assertThat(matches).hasSize(1)
        assertThat(matches.single().references.map { it.id }).containsExactly(10L)
    }

    @Test
    fun citationTextMatcherHandlesLineWrappedCitation() {
        val lines = listOf(
            "Transmitted (Christiansen",
            "and Chater, 2016, 2015).",
        )
        val chars = ArrayList<PdfChar>()
        var charIndex = 0
        lines.forEachIndexed { lineIndex, line ->
            line.forEach { c ->
                val x = charIndex * 0.01f
                chars += PdfChar(
                    text = c.toString(),
                    rect = PdfNormalizedRect(x, lineIndex * 0.05f, x + 0.009f, lineIndex * 0.05f + 0.04f),
                    quad = PdfQuad(x, 0f, x, 0f, x, 0f, x, 0f),
                    lineIndex = lineIndex,
                    charIndex = charIndex,
                    isWhitespace = c.isWhitespace(),
                )
                charIndex++
            }
        }
        val rects = CitationTextMatcher(chars).rects("(Christiansen and Chater, 2016, 2015)")
        assertThat(rects).hasSize(2)
    }

    private fun reference(id: Long, order: Int, raw: String) = PaperReferenceEntity(
        id = id,
        paperId = 1L,
        copyId = 1L,
        orderIndex = order,
        rawText = raw,
        pageIndex = 1,
        rectsJson = "[]",
        year = Regex("""\b(19|20)\d{2}\b""").find(raw)?.value?.toIntOrNull(),
    )
}
