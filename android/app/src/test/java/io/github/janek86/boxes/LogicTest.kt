package io.github.janek86.boxes

import io.github.janek86.boxes.data.Place
import io.github.janek86.boxes.domain.pathTo
import io.github.janek86.boxes.ui.errorText
import io.github.janek86.boxes.ui.serverErrorText
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Test

class LogicTest {
    private fun place(id: String, parent: String?) = Place(id, "h", parent, id, "box", id, "", null)

    @Test fun pathGoesFromTopToBottom() {
        val places = listOf(place("box", "shelf"), place("cellar", null), place("shelf", "cellar"))
        assertEquals(listOf("cellar", "shelf", "box"), places.pathTo("box").map { it.id })
    }

    @Test fun pathOfUnknownPlaceIsEmpty() {
        assertEquals(emptyList<Place>(), listOf(place("a", null)).pathTo("b"))
        assertEquals(emptyList<Place>(), listOf(place("a", null)).pathTo(null))
    }

    @Test fun pathEndsDespiteLoop() {
        assertEquals(2, listOf(place("a", "b"), place("b", "a")).pathTo("a").size)
    }

    @Test fun errorsAreExplained() {
        assertEquals(R.string.error_offline, errorText(IOException()))
        assertEquals(R.string.error_place_not_empty, serverErrorText("place_not_empty"))
        assertEquals(R.string.error_unknown, serverErrorText("x"))
    }
}
