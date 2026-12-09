package io.github.raccoon00.papyrus.core.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ReferenceUrlTest {
    @Test
    fun joinsUrlSplitAfterHostDot() {
        val raw = "Jermyn, A., Olah, C., and Conerly, T. Circuits updates - january 2024. " +
            "Transformer Circuits Thread, 2024. URL https://transformer-circuits. " +
            "pub/2024/jan-update/index.html#attnsuperposition."

        assertThat(ReferenceUrl.extract(raw))
            .isEqualTo("https://transformer-circuits.pub/2024/jan-update/index.html#attnsuperposition")
    }

    @Test
    fun joinsUrlSplitAfterSlash() {
        val raw = "McGrath, T., et al. Acquisition of chess knowledge in alphazero. " +
            "CoRR, abs/2111.09259, 2021. URL https://arxiv.org/ abs/2111.09259."

        assertThat(ReferenceUrl.extract(raw)).isEqualTo("https://arxiv.org/abs/2111.09259")
    }

    @Test
    fun joinsDoiUrlAndKeepsBalancedParentheses() {
        val raw = "Campbell, M. Deep blue. Artif. Intell., 134(1-2):57-83, 2002. " +
            "URL https://doi.org/ 10.1016/S0004-3702(01)00129-1."

        assertThat(ReferenceUrl.extract(raw))
            .isEqualTo("https://doi.org/10.1016/S0004-3702(01)00129-1")
    }

    @Test
    fun joinsMultipleFragments() {
        val raw = "Jenner, E., et al. Evidence of learned look-ahead. 2024. " +
            "URL http://papers. nips.cc/paper_files/paper/2024/hash/ " +
            "37d9f19150fce07bced2a81fc87d47a6-Abstract-Conference.html."

        assertThat(ReferenceUrl.extract(raw)).isEqualTo(
            "http://papers.nips.cc/paper_files/paper/2024/hash/" +
                "37d9f19150fce07bced2a81fc87d47a6-Abstract-Conference.html",
        )
    }

    @Test
    fun joinsUppercasePathSegmentAfterHyphen() {
        val raw = "Jenner, E., et al. Evidence of learned look-ahead. 2024. " +
            "URL http://papers. nips.cc/paper_files/paper/2024/hash/ " +
            "37d9f19150fce07bced2a81fc87d47a6- Abstract-Conference.html."

        assertThat(ReferenceUrl.extract(raw)).isEqualTo(
            "http://papers.nips.cc/paper_files/paper/2024/hash/" +
                "37d9f19150fce07bced2a81fc87d47a6-Abstract-Conference.html",
        )
    }

    @Test
    fun joinsUppercaseFragmentAfterSeparator() {
        val raw = "Chalnev, S., et al. Improving steering vectors. 2024. " +
            "doi: 10.48550/ARXIV. 2411.02193. URL https://doi. org/10.48550/ARXIV. 2411.02193."

        assertThat(ReferenceUrl.extract(raw))
            .isEqualTo("https://doi.org/10.48550/ARXIV.2411.02193")
    }

    @Test
    fun doesNotSwallowFollowingYearOrSentence() {
        val withYear = "Foo, A. Title. 2024. URL https://example.com/path. 2024."
        val withWords = "Foo, A. Title. 2024. URL https://example.com/path and more."

        assertThat(ReferenceUrl.extract(withYear)).isEqualTo("https://example.com/path")
        assertThat(ReferenceUrl.extract(withWords)).isEqualTo("https://example.com/path")
    }

    @Test
    fun normalizesSchemeLessWwwUrl() {
        val raw = "Some blog post. URL www.example.com/posts/one."

        assertThat(ReferenceUrl.extract(raw)).isEqualTo("https://www.example.com/posts/one")
    }

    @Test
    fun rejectsNonHttpValues() {
        assertThat(ReferenceUrl.normalize("mailto:someone@example.com")).isNull()
        assertThat(ReferenceUrl.normalize("javascript:alert(1)")).isNull()
        assertThat(ReferenceUrl.normalize("not a url")).isNull()
    }
}
