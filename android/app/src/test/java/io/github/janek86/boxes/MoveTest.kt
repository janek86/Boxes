package io.github.janek86.boxes

import io.github.janek86.boxes.data.Place
import io.github.janek86.boxes.domain.matching
import io.github.janek86.boxes.domain.moveTargets
import io.github.janek86.boxes.ui.serverErrorText
import org.junit.Assert.assertEquals
import org.junit.Test

class MoveTest {
    private fun place(id: String, parent: String?, name: String = id) = Place(id, "h", parent, name, "box", id, "", null)

    // Piwnica > Regał > Karton 7 > Pudełko; Strych > Karton 8
    private val places = listOf(
        place("cellar", null, "Piwnica"), place("shelf", "cellar", "Regał"),
        place("box7", "shelf", "Karton 7"), place("small", "box7", "Pudełko"),
        place("attic", null, "Strych"), place("box8", "attic", "Karton 8"),
    )

    @Test fun itemCanGoAnywhereButWhereItIs() {
        val targets = moveTargets(places, moving = null, current = "box7")
        assertEquals(listOf("cellar", "shelf", "small", "attic", "box8"), targets.map { it.place.id })
        assertEquals("Piwnica › Regał › Karton 7 › Pudełko", targets.single { it.place.id == "small" }.path)
    }

    @Test fun placeCannotGoInsideItself() {
        val targets = moveTargets(places, moving = "shelf", current = "cellar")
        assertEquals(listOf("attic", "box8"), targets.map { it.place.id })
    }

    @Test fun loopInCopyDoesNotHang() {
        val loop = listOf(place("a", "b"), place("b", "a"), place("c", null))
        assertEquals(listOf("c"), moveTargets(loop, moving = "a", current = null).map { it.place.id })
    }

    @Test fun filterMatchesAnyPartOfThePath() {
        val targets = moveTargets(places, moving = null, current = null)
        // A place inside a box matches too: its path contains the box.
        assertEquals(listOf("box7", "small", "box8"), targets.matching("karton").map { it.place.id })
        assertEquals(listOf("box7", "small"), targets.matching("piwnica karton").map { it.place.id })
        assertEquals(listOf("shelf", "box7", "small"), targets.matching("REGAL").map { it.place.id })
        assertEquals(targets, targets.matching(" "))
    }

    @Test fun moveErrorsAreExplained() {
        assertEquals(R.string.error_place_cycle, serverErrorText("place_cycle"))
        assertEquals(R.string.error_moved_missing, serverErrorText("item_missing"))
        assertEquals(R.string.error_moved_missing, serverErrorText("place_missing"))
        assertEquals(R.string.error_place_missing, serverErrorText("target_place_missing"))
    }
}
