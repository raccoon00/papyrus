package io.github.raccoon00.papyrus.discovery

import io.github.raccoon00.papyrus.core.db.Decision
import io.github.raccoon00.papyrus.pdf.PdfAnalysis
import java.util.Locale
import kotlin.math.abs
import javax.inject.Inject
import javax.inject.Singleton

data class Classification(
    val decision: String,
    val score: Double,
    val reasons: List<String>,
)

@Singleton
class PaperClassifier @Inject constructor() {
    fun classify(analysis: PdfAnalysis, fileName: String): Classification {
        val reasons = ArrayList<String>()
        var score = 0.0
        val text = analysis.firstPageText.lowercase(Locale.ROOT)
        val tail = analysis.tailText.lowercase(Locale.ROOT)
        val allText = "$text\n$tail"

        fun add(points: Double, reason: String) {
            score += points
            reasons += if (points >= 0) "+$reason" else "-$reason"
        }

        if (analysis.arxivId != null) add(6.0, "arxiv_id:${analysis.arxivId}")
        if (analysis.doi != null) add(4.0, "doi")
        if (Regex("\\babstract\\b").containsMatchIn(text)) add(3.0, "abstract")
        if (Regex("\\b(index terms|keywords|ccs concepts)\\b").containsMatchIn(text)) add(2.0, "index_terms")
        val hasReferences = hasReferenceSection(tail)
        if (hasReferences) add(3.0, "references")
        val producer = "${analysis.metadataProducer.orEmpty()} ${analysis.metadataCreator.orEmpty()}"
        if (Regex("latex|pdftex|xetex|luatex|xdvipdfmx|context|arxiv genpdf", RegexOption.IGNORE_CASE).containsMatchIn(producer)) {
            add(2.0, "latex_source")
        }
        if (!analysis.title.isNullOrBlank() && analysis.authors.isNotEmpty()) add(1.0, "title_author_block")
        if (analysis.pageCount in 3..80) add(1.0, "paper_length")
        if (Regex(
                "proceedings|conference|journal|preprint|arxiv|acm transactions|" +
                    "ieee transactions|ieee access|springer|elsevier",
            ).containsMatchIn(text)
        ) {
            add(1.0, "scholarly_template")
        }

        if (analysis.pageCount >= 150) add(-3.0, "book_length_150+")
        if (analysis.pageCount >= 300) add(-3.0, "book_length_300+")
        if (Regex("table of contents").containsMatchIn(text)) add(-4.0, "table_of_contents")
        if (Regex("\\bisbn\\b").containsMatchIn(allText)) add(-4.0, "isbn")

        val frontMatter = buildString {
            append(analysis.title.orEmpty())
            append(' ')
            append(analysis.metadataTitle.orEmpty())
            append(' ')
            append(fileName)
            append(' ')
            append(text.take(900))
        }
        if (Regex(
                "\\bdatasheet\\b|\\bdata sheet\\b|\\btechnical reference\\b|\\buser guide\\b|" +
                    "\\bhardware design guidelines\\b|\\bapplication note\\b|\\bproduct specification\\b|" +
                    "\\breference manual\\b|\\bprogramming guide\\b",
            ).containsMatchIn(frontMatter)
        ) add(-6.0, "technical_documentation")

        val slideProducer = Regex(
            "powerpoint|keynote|impress|google slides|beamer",
            RegexOption.IGNORE_CASE,
        ).containsMatchIn(producer)
        val slideGeometry = analysis.pageWidth > analysis.pageHeight * 1.15f &&
            analysis.pageCount in 3..400 &&
            !Regex("\\babstract\\b").containsMatchIn(text)
        if (slideProducer || slideGeometry) add(-6.0, "presentation_or_slides")
        if (Regex(
                "boarding pass|посадочный талон|ticket|receipt|invoice|билет|квитанция|order number|" +
                    "акт проверки|приказ|заявление|справка|ведомость",
            ).containsMatchIn(text)
        ) add(-8.0, "form_or_admin_document")
        if (analysis.pageCount <= 2 && analysis.arxivId == null && analysis.doi == null &&
            !Regex("\\babstract\\b").containsMatchIn(text)
        ) add(-2.0, "too_short_for_paper")
        if (!analysis.hasTextLayer && analysis.arxivId == null && analysis.doi == null && !analysis.ocrUsed) {
            add(-3.0, "no_text_layer")
        }
        if (analysis.arxivId == null && analysis.doi == null &&
            !Regex("\\babstract\\b").containsMatchIn(text) &&
            !hasReferences
        ) add(-3.0, "no_scholarly_signals")
        if (Regex("типовые задачи|экзаменационн|варианты 20\\d\\d|план лекций|конспект лекций").containsMatchIn(text) &&
            !Regex("\\babstract\\b").containsMatchIn(text)
        ) add(-3.0, "problem_set_or_lecture_notes")
        if (Regex("calibre|pragmatic bookshelf|adobe indesign").containsMatchIn(producer) &&
            !Regex("\\babstract\\b").containsMatchIn(text)
        ) add(-2.0, "book_producer")
        if (analysis.ocrUsed && analysis.title == null && analysis.authors.isEmpty() &&
            !Regex("\\babstract\\b").containsMatchIn(text)
        ) add(-2.0, "ocr_without_scholarly_structure")

        val decision = when {
            score >= 5.0 -> Decision.PAPER
            score >= 2.5 -> Decision.UNCERTAIN
            else -> Decision.NOT_PAPER
        }
        return Classification(decision, score, reasons)
    }

    private fun hasReferenceSection(tail: String): Boolean {
        if (tail.isBlank()) return false
        val heading = tail.lineSequence()
            .map { line -> line.replace(Regex("""\s+"""), "").uppercase(Locale.ROOT) }
            .any { normalized ->
                normalized == "REFERENCES" ||
                    normalized == "BIBLIOGRAPHY" ||
                    normalized == "ЛИТЕРАТУРА" ||
                    normalized.startsWith("СПИСОКЛИТЕРАТУРЫ")
            }
        if (heading) return true
        return Regex("""(?m)^\s*\[\d+\]""").findAll(tail).count() >= 5
    }
}
