package io.github.raccoon00.papyrus.core.db

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ReferenceRectsTest {
    @Test
    fun rectsRoundTripThroughJson() {
        val rects = listOf(
            ReferenceRect(0.1f, 0.2f, 0.3f, 0.4f),
            ReferenceRect(0.5f, 0.6f, 0.7f, 0.8f),
        )
        assertThat(ReferenceRects.decode(ReferenceRects.encode(rects))).isEqualTo(rects)
    }

    @Test
    fun invalidJsonFallsBackToEmpty() {
        assertThat(ReferenceRects.decode("not json")).isEmpty()
    }
}
