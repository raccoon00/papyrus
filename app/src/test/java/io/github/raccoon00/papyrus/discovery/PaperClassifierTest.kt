package io.github.raccoon00.papyrus.discovery

import com.google.common.truth.Truth.assertThat
import io.github.raccoon00.papyrus.core.db.Decision
import io.github.raccoon00.papyrus.pdf.PdfAnalysis
import org.junit.Test

class PaperClassifierTest {
    private val classifier = PaperClassifier()

    @Test
    fun arxivPaperIsAccepted() {
        val result = classifier.classify(
            analysis(
                pageCount = 8,
                firstPage = "Robust bootstrap\nShahab Basiri, Esa Ollila\nAbstract—In this paper we address...\nIndex Terms—bootstrap, big data.\nI. INTRODUCTION",
                tail = "References\n[1] A. Author...",
                arxivId = "1504.02382",
                producer = "pdfTeX",
            ),
            "1504.02382v2.pdf",
        )
        assertThat(result.decision).isEqualTo(Decision.PAPER)
        assertThat(result.score).isAtLeast(10.0)
        assertThat(result.reasons).contains("+arxiv_id:1504.02382")
    }

    @Test
    fun paperWithoutEmbeddedMetadataStillAccepted() {
        val result = classifier.classify(
            analysis(
                pageCount = 4,
                firstPage = "Multi-View Risk Classification\nAbstract\nIn the last years...",
                tail = "References\n[1] A. Author...",
            ),
            "kdf2020_paper_19_highlighted.pdf",
        )
        assertThat(result.decision).isEqualTo(Decision.PAPER)
    }

    @Test
    fun bookIsRejected() {
        val result = classifier.classify(
            analysis(
                pageCount = 538,
                firstPage = "Learning Go\nAn Idiomatic Approach\nTable of Contents\nChapter 1",
                tail = "Index\nChapter 30",
            ),
            "Learning Go.pdf",
        )
        assertThat(result.decision).isEqualTo(Decision.NOT_PAPER)
        assertThat(result.reasons).contains("-book_length_150+")
    }

    @Test
    fun problemSetIsRejected() {
        val result = classifier.classify(
            analysis(
                pageCount = 52,
                firstPage = "Типовые задачи вступительного экзамена\nВарианты 2019-2025\nУчебный справочник",
                tail = "Программа 2026",
                producer = "xdvipdfmx",
            ),
            "Типовые_задачи.pdf",
        )
        assertThat(result.decision).isEqualTo(Decision.NOT_PAPER)
    }

    @Test
    fun boardingPassIsRejected() {
        val result = classifier.classify(
            analysis(
                pageCount = 2,
                firstPage = "BOARDING PASS / ПОСАДОЧНЫЙ ТАЛОН\nPassenger name: CHEKMENEV",
                tail = "",
            ),
            "BoardPass.pdf",
        )
        assertThat(result.decision).isEqualTo(Decision.NOT_PAPER)
        assertThat(result.reasons).contains("-form_or_admin_document")
    }

    @Test
    fun tableOfContentsGuideIsRejected() {
        val result = classifier.classify(
            analysis(
                pageCount = 13,
                firstPage = "Compose + Hilt + Room Guide\nTable of Contents\nWhat you are building",
                tail = "Dependency Injection (Hilt module)",
            ),
            "Compose_Hilt_Room_Guide.pdf",
        )
        assertThat(result.decision).isEqualTo(Decision.NOT_PAPER)
    }


    @Test
    fun datasheetIsRejected() {
        val result = classifier.classify(
            analysis(
                pageCount = 87,
                firstPage = "ESP32-S3 Series\nDatasheet Version 2.2\n2.4 GHz Wi-Fi (IEEE 802.11b/g/n)",
                tail = "Disclaimer\nInformation including URL references is subject to change.",
                producer = "xdvipdfmx (20240407)",
            ),
            "esp32-s3_datasheet_en.pdf",
        )
        assertThat(result.decision).isEqualTo(Decision.NOT_PAPER)
        assertThat(result.reasons).contains("-technical_documentation")
        assertThat(result.reasons).doesNotContain("+references")
    }

    @Test
    fun powerpointDeckIsRejected() {
        val result = classifier.classify(
            PdfAnalysis(
                pageCount = 26,
                pageWidth = 960f,
                pageHeight = 540f,
                pageWidths = List(26) { 960f },
                pageHeights = List(26) { 540f },
                metadataTitle = "Анализ данных в биологии и медицине",
                metadataAuthors = listOf("Кутьков Юрий Юрьевич"),
                metadataKeywords = emptyList(),
                metadataSubject = null,
                metadataCreator = "Microsoft PowerPoint 2016",
                metadataProducer = "Microsoft PowerPoint 2016",
                firstPageText = "",
                firstThreePagesText = "",
                tailText = "References\n[1] A slide",
                lines = emptyList(),
                title = "Анализ данных в биологии и медицине",
                authors = listOf("Кутьков Юрий Юрьевич"),
                keywords = emptyList(),
                abstractText = null,
                doi = null,
                arxivId = null,
                fingerprint = "fp",
                ocrUsed = false,
                hasTextLayer = false,
                fileSize = 1,
                lastModified = 1,
            ),
            "Орг.собрание ФТиАД 2026.pdf",
        )
        assertThat(result.decision).isEqualTo(Decision.NOT_PAPER)
        assertThat(result.reasons).contains("-presentation_or_slides")
    }

    @Test
    fun spacedReferencesHeadingIsRecognized() {
        val result = classifier.classify(
            analysis(
                pageCount = 8,
                firstPage = "A paper\nAlice Author\nAbstract—something",
                tail = "R EFERENCES\n[1] A. Author",
                arxivId = "1504.02382",
            ),
            "paper.pdf",
        )
        assertThat(result.reasons).contains("+references")
    }

    private fun analysis(
        pageCount: Int,
        firstPage: String,
        tail: String,
        arxivId: String? = null,
        doi: String? = null,
        producer: String? = null,
    ) = PdfAnalysis(
        pageCount = pageCount,
        pageWidth = 612f,
        pageHeight = 792f,
        pageWidths = List(pageCount) { 612f },
        pageHeights = List(pageCount) { 792f },
        metadataTitle = null,
        metadataAuthors = emptyList(),
        metadataKeywords = emptyList(),
        metadataSubject = null,
        metadataCreator = producer,
        metadataProducer = producer,
        firstPageText = firstPage,
        firstThreePagesText = firstPage,
        tailText = tail,
        lines = emptyList(),
        title = "Some title",
        authors = listOf("Some Author"),
        keywords = emptyList(),
        abstractText = null,
        doi = doi,
        arxivId = arxivId,
        fingerprint = "fp",
        ocrUsed = false,
        hasTextLayer = true,
        fileSize = 1,
        lastModified = 1,
    )
}
