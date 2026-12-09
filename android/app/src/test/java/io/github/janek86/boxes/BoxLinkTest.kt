package io.github.janek86.boxes

import io.github.janek86.boxes.domain.boxCodeFrom
import io.github.janek86.boxes.domain.boxLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BoxLinkTest {
    @Test fun linkUsesTheWorkingDomain() {
        assertEquals("https://boxes.atsorin.com/b/K7XM2P9QRT4A", boxLink("K7XM2P9QRT4A"))
    }

    @Test fun codeIsReadFromLabel() {
        assertEquals("K7XM2P9QRT4A", boxCodeFrom("https://boxes.atsorin.com/b/K7XM2P9QRT4A"))
        assertEquals("K7XM2P9QRT4A", boxCodeFrom("HTTPS://Boxes.Atsorin.com/b/k7xm2p9qrt4a/"))
        assertEquals("K7XM2P9QRT4A", boxCodeFrom("boxes.atsorin.com/b/K7XM2P9QRT4A"))
        assertEquals("K7XM2P9QRT4A", boxCodeFrom(" k7xm2p9qrt4a "))
    }

    @Test fun otherCodesAreNotBoxes() {
        assertNull(boxCodeFrom("https://example.com/b/K7XM2P9QRT4A"))
        assertNull(boxCodeFrom("https://boxes.atsorin.com.evil.test/b/K7XM2P9QRT4A"))
        assertNull("0 is never drawn", boxCodeFrom("https://boxes.atsorin.com/b/K7XM2P9QRT40"))
        assertNull(boxCodeFrom("9788375780635"))
    }
}
