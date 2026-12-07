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
