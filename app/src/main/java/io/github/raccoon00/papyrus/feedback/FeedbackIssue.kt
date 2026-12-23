package io.github.raccoon00.papyrus.feedback

import okhttp3.HttpUrl.Companion.toHttpUrl

data class FeedbackPaper(
    val title: String,
    val authors: List<String>,
    val doi: String?,
    val arxivId: String?,
    val fileName: String,
)

object FeedbackIssue {
    const val MAX_MESSAGE_LENGTH = 4000
    private const val ISSUE_URL = "https://github.com/raccoon00/papyrus/issues/new"

    fun buildUrl(
        message: String,
        paper: FeedbackPaper?,
        appVersion: String,
        androidVersion: String,
        device: String,
    ): String {
        val trimmed = message.trim()
        return ISSUE_URL.toHttpUrl().newBuilder()
            .addQueryParameter("title", issueTitle(trimmed))
            .addQueryParameter("body", issueBody(trimmed, paper, appVersion, androidVersion, device))
            .build()
            .toString()
    }

    internal fun issueTitle(message: String): String {
        val firstLine = message.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            ?: return "Papyrus feedback"
        val snippet = if (firstLine.length > 72) firstLine.take(72).trimEnd() + "…" else firstLine
        return "Feedback: $snippet"
    }

    internal fun issueBody(
        message: String,
        paper: FeedbackPaper?,
        appVersion: String,
        androidVersion: String,
        device: String,
    ): String = buildString {
        appendLine(message)
        appendLine()
        appendLine("---")
        if (paper != null) {
            appendLine()
            appendLine("### Paper")
            appendLine("- Title: ${paper.title}")
            if (paper.authors.isNotEmpty()) {
                appendLine("- Authors: ${paper.authors.joinToString(", ")}")
            }
            paper.doi?.takeIf { it.isNotBlank() }?.let { appendLine("- DOI: $it") }
            paper.arxivId?.takeIf { it.isNotBlank() }?.let { appendLine("- arXiv: $it") }
            if (paper.fileName.isNotBlank()) appendLine("- File: ${paper.fileName}")
        }
        appendLine()
        appendLine("### App")
        appendLine("- Papyrus: $appVersion")
        appendLine("- Android: $androidVersion")
        if (device.isNotBlank()) appendLine("- Device: $device")
    }
}
