package io.github.raccoon00.papyrus.viewer

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CitationDisplayTest {
    @Test
    fun keepsExistingBracketMarker() {
        assertThat(citationReferenceText(1, "[1] T. Brown, B. Mann, and N. Ryder."))
            .isEqualTo("[1] T. Brown, B. Mann, and N. Ryder.")
    }

    @Test
    fun keepsExistingNumberDotMarker() {
        assertThat(citationReferenceText(2, "2. C. Browne, E. Powley, and D. Whitehouse."))
            .isEqualTo("2. C. Browne, E. Powley, and D. Whitehouse.")
    }

    @Test
    fun addsMarkerWhenMissing() {
        assertThat(citationReferenceText(3, "M. Campbell, A. J. Hoane, and F. Hsu. Deep blue."))
            .isEqualTo("[3] M. Campbell, A. J. Hoane, and F. Hsu. Deep blue.")
    }

    @Test
    fun leavesAuthorYearEntriesAlone() {
        assertThat(citationReferenceText(null, "McGrath, T., et al. Acquisition of chess knowledge."))
            .isEqualTo("McGrath, T., et al. Acquisition of chess knowledge.")
    }
}
