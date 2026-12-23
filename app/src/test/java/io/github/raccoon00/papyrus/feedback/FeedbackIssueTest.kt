package io.github.raccoon00.papyrus.feedback

import com.google.common.truth.Truth.assertThat
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Test

class FeedbackIssueTest {
    @Test
    fun `url prefills title message and app info without paper`() {
        val url = FeedbackIssue.buildUrl(
            message = "The page slider jumps\nsecond line",
            paper = null,
            appVersion = "0.1.0 (1)",
            androidVersion = "15 (API 35)",
            device = "Google Pixel 8",
        )

        val parsed = url.toHttpUrl()
        assertThat(parsed.host).isEqualTo("github.com")
        assertThat(parsed.encodedPath).isEqualTo("/raccoon00/papyrus/issues/new")
        assertThat(parsed.queryParameter("title")).isEqualTo("Feedback: The page slider jumps")
        val body = parsed.queryParameter("body")!!
        assertThat(body).contains("The page slider jumps\nsecond line")
        assertThat(body).doesNotContain("### Paper")
        assertThat(body).contains("- Papyrus: 0.1.0 (1)")
        assertThat(body).contains("- Android: 15 (API 35)")
        assertThat(body).contains("- Device: Google Pixel 8")
    }

    @Test
    fun `url includes paper metadata when present`() {
        val url = FeedbackIssue.buildUrl(
            message = "Wrong title",
            paper = FeedbackPaper(
                title = "Attention Is All You Need",
                authors = listOf("Ashish Vaswani", "Noam Shazeer"),
                doi = "10.1000/example",
                arxivId = "1706.03762",
                fileName = "1706.03762v7.pdf",
            ),
            appVersion = "0.1.0 (1)",
            androidVersion = "15 (API 35)",
            device = "Google Pixel 8",
        )

        val body = url.toHttpUrl().queryParameter("body")!!
        assertThat(body).contains("### Paper")
        assertThat(body).contains("- Title: Attention Is All You Need")
        assertThat(body).contains("- Authors: Ashish Vaswani, Noam Shazeer")
        assertThat(body).contains("- DOI: 10.1000/example")
        assertThat(body).contains("- arXiv: 1706.03762")
        assertThat(body).contains("- File: 1706.03762v7.pdf")
    }

    @Test
    fun `long first line is truncated in title`() {
        val title = FeedbackIssue.issueTitle("a".repeat(100))
        assertThat(title).hasLength("Feedback: ".length + 73)
        assertThat(title).endsWith("…")
    }

    @Test
    fun `blank message gets fallback title`() {
        assertThat(FeedbackIssue.issueTitle("   \n  ")).isEqualTo("Papyrus feedback")
    }
}
