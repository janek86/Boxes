package io.github.janek86.boxes

import io.github.janek86.boxes.data.Item
import io.github.janek86.boxes.data.Place
import io.github.janek86.boxes.domain.SearchableItem
import io.github.janek86.boxes.domain.fold
import io.github.janek86.boxes.domain.placePaths
import io.github.janek86.boxes.domain.popularTags
import io.github.janek86.boxes.domain.search
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchTest {
    private fun place(id: String, parent: String?, name: String = id) = Place(id, "h", parent, name, "box", id, "", null)

    private fun item(
        name: String,
        author: String? = null,
        description: String = "",
        barcode: String? = null,
        tags: List<String> = emptyList(),
    ) = Item(name, "h", "box", name, description, 1, "keep", null, "PLN", null,
        if (author != null) "book" else "other", author, barcode, tags, "", null)

    private val items = listOf(
        item("Żółta kurtka", tags = listOf("dla chłopca", "rozmiar 128", "zimowe")),
        item("Kurtka przeciwdeszczowa", tags = listOf("damskie", "rozmiar M")),
        item("Ostatnie życzenie", author = "Andrzej Sapkowski", barcode = "9788375780635"),
        item("Lampki choinkowe", description = "Łańcuch LED, 10 m"),
        item("Spodnie narciarskie", tags = listOf("dla chłopca", "rozmiar 134", "zimowe")),
    ).map(::SearchableItem)

    private val places = listOf(place("cellar", null, "Piwnica"), place("shelf", "cellar", "Regał"), place("box", "shelf", "Karton zimowy"))

    private fun names(query: String, tags: Set<String> = emptySet()) =
        search(items, places, query, tags).items.map { it.name }

    @Test fun foldingIgnoresPolishLettersAndCase() {
        assertEquals("zolta lodz lancuch", fold("  ŻÓŁTA  Łódź łańcuch "))
    }

    @Test fun findsWithoutPolishLetters() {
        assertEquals(listOf("Żółta kurtka"), names("zolta"))
        assertEquals(listOf("Ostatnie życzenie"), names("ZYCZENIE"))
        assertEquals(listOf("Lampki choinkowe"), names("lancuch"))
    }

    @Test fun everyWordMustMatchAnywhere() {
        assertEquals(listOf("Ostatnie życzenie"), names("sapkow ostat"))
        assertEquals(emptyList<String>(), names("kurtka sapkowski"))
    }

    @Test fun nameMatchesComeFirst() {
        // "kurtka" begins one name, is inside another, and only a tag of a third would match "zimowe".
        assertEquals(listOf("Kurtka przeciwdeszczowa", "Żółta kurtka"), names("kurtka"))
    }

    @Test fun findsByIsbnTypedWithHyphens() {
        assertEquals(listOf("Ostatnie życzenie"), names("978-83-7578-063-5"))
        assertEquals(listOf("Ostatnie życzenie"), names("9788375780635"))
    }

    @Test fun tagsFilterTogetherWithText() {
        assertEquals(listOf("Spodnie narciarskie", "Żółta kurtka"), names("", setOf("Dla chłopca", "zimowe")).sorted())
        assertEquals(listOf("Żółta kurtka"), names("kurtka", setOf("dla chlopca")))
        assertEquals(emptyList<String>(), names("", setOf("rozmiar 128", "damskie")))
    }

    @Test fun placesAreFoundByNameButNotByTags() {
        assertEquals(listOf("Karton zimowy"), search(items, places, "zimow", emptySet()).places.map { it.name })
        assertEquals(emptyList<Place>(), search(items, places, "", setOf("zimowe")).places)
    }

    @Test fun nothingTypedFindsNothing() {
        assertEquals(0, search(items, places, "  ", emptySet()).let { it.items.size + it.places.size })
    }

    @Test fun pathsGoFromTopDown() {
        val paths = placePaths(places + place("a", "b") + place("b", "a"))
        assertEquals("Piwnica › Regał › Karton zimowy", paths["box"])
        assertEquals("b › a", paths["a"])
    }

    @Test fun mostUsedTagsFirst() {
        assertEquals(listOf("dla chłopca", "zimowe", "damskie"), popularTags(items.map { it.item }, limit = 3))
    }
}
