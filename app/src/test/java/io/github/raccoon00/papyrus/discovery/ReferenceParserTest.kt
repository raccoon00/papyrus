package io.github.raccoon00.papyrus.discovery

import com.google.common.truth.Truth.assertThat
import io.github.raccoon00.papyrus.pdf.PdfLine
import org.junit.Test

class ReferenceParserTest {
    @Test
    fun parsesAclStyleAuthorYearReferencesWithHangingIndent() {
        val page = ReferencePage(
            index = 9,
            width = 600f,
            height = 800f,
            lines = listOf(
                line("References", 70.9f, 650f),
                // Left column
                line("Sina Alemohammad, Josue Casco-Rodriguez, Lorenzo", 70.9f, 675f),
                line("Luzi, Ahmed Imtiaz Humayun, and Richard G. Baraniuk.", 81.8f, 687f),
                line("2024. Self-consuming generative models go MAD.", 81.8f, 699f),
                // Right column
                line("Morten H. Christiansen and Nick Chater. 2015. The", 306.1f, 75f),
                line("now-or-never bottleneck: A fundamental constraint", 317.1f, 87f),
                line("on language. Behavioral and Brain Sciences, 39.", 317.1f, 99f),
                line("Morten H. Christiansen and Nick Chater. 2016. Lan-", 306.1f, 120f),
                line("guage as Shaped by the Brain, page 19-65.", 317.1f, 132f),
            ),
        )
        val refs = ReferenceParser.parse(listOf(page))
        assertThat(refs).hasSize(3)
        assertThat(refs[0].rawText).contains("Sina Alemohammad")
        assertThat(refs[0].rawText).contains("Self-consuming generative models go MAD")
        assertThat(refs[0].year).isEqualTo(2024)
        assertThat(refs[1].rawText).contains("Morten H. Christiansen and Nick Chater. 2015")
        assertThat(refs[1].year).isEqualTo(2015)
        assertThat(refs[2].rawText).contains("Language as Shaped by the Brain")
        assertThat(refs[2].rawText).doesNotContain("Lan- guage")
    }

    @Test
    fun stillParsesCommaAuthorYearStyleWithoutYearInFirstLine() {
        val page = ReferencePage(
            index = 5,
            width = 600f,
            height = 800f,
            lines = listOf(
                line("References", 50f, 100f),
                line("Smith, J., and Doe, A.", 50f, 130f),
                line("A useful paper title. Journal of Tests,", 60f, 142f),
                line("12(3):45-67, 2020.", 60f, 154f),
            ),
        )
        val refs = ReferenceParser.parse(listOf(page))
        assertThat(refs).hasSize(1)
        assertThat(refs[0].rawText).contains("Smith, J., and Doe, A.")
        assertThat(refs[0].rawText).contains("2020")
        assertThat(refs[0].year).isEqualTo(2020)
    }

    @Test
    fun parsesNumberedReferences() {
        val page = ReferencePage(
            index = 2,
            width = 600f,
            height = 800f,
            lines = listOf(
                line("REFERENCES", 50f, 100f),
                line("[1] A. Author and B. Author. A paper title.", 50f, 130f),
                line("Journal, 2019.", 60f, 142f),
                line("[2] C. Other. Another paper.", 50f, 160f),
                line("Proceedings, 2021.", 60f, 172f),
            ),
        )
        val refs = ReferenceParser.parse(listOf(page))
        assertThat(refs).hasSize(2)
        assertThat(refs[0].citationNumber).isEqualTo(1)
        assertThat(refs[0].rawText).contains("A paper title")
        assertThat(refs[0].year).isEqualTo(2019)
        assertThat(refs[1].citationNumber).isEqualTo(2)
    }


    @Test
    fun parsesNoIndentSingleColumnReferencesWithSameRowFragmentsAndSkipsWatermark() {
        val page = ReferencePage(
            index = 3,
            width = 600f,
            height = 800f,
            lines = listOf(
                line("References", 400f, 500f),
                line("Downloaded by someone at 03:45", -0.5f, 250f),
                line("Miner, G.; Elder, J.; and Delen,", 320f, 530f),
                line("D. 2012. Practical Text Mining and Statistical Analysis.", 320f, 541f),
                line("PricewaterhouseCoopers.", 320f, 570f),
                line("2014.", 440f, 570f),
                line("Know your customer: Quick reference guide.", 490f, 570f),
            ),
        )
        val refs = ReferenceParser.parse(listOf(page))
        assertThat(refs).hasSize(2)
        assertThat(refs[0].rawText).contains("Miner, G.")
        assertThat(refs[0].rawText).contains("D. 2012. Practical Text Mining")
        assertThat(refs[0].year).isEqualTo(2012)
        assertThat(refs[1].rawText).startsWith("PricewaterhouseCoopers. 2014.")
        assertThat(refs[1].year).isEqualTo(2014)
    }

    @Test
    fun carriesReferenceAcrossPageBreakAndIgnoresArxivYearPrefix() {
        val pageOne = ReferencePage(
            index = 0,
            width = 600f,
            height = 800f,
            lines = listOf(
                line("References", 50f, 80f),
                line("Paulo, G., Mallen, A., and Belrose, N. Auto-", 307f, 740f),
            ),
        )
        val pageTwo = ReferencePage(
            index = 1,
            width = 600f,
            height = 800f,
            lines = listOf(
                line("matically interpreting features. 2025.", 317f, 80f),
                line("Another, A. A second reference. 2020.", 307f, 110f),
            ),
        )
        val refs = ReferenceParser.parse(listOf(pageOne, pageTwo))
        assertThat(refs).hasSize(2)
        assertThat(refs[0].pageIndex).isEqualTo(0)
        assertThat(refs[0].rawText).contains("Automatically interpreting")
        assertThat(refs[0].year).isEqualTo(2025)
        assertThat(refs[1].year).isEqualTo(2020)
        assertThat(findReferenceYear("arXiv:2002.08909, 2022.")).isEqualTo(2022)
    }

    private fun line(text: String, x: Float, y: Float) = PdfLine(
        text = text,
        fontSize = 10f,
        fontName = "Test",
        x0 = x,
        y0 = y,
        x1 = x + 220f,
        y1 = y + 10f,
        pageHeight = 800f,
    )
}
