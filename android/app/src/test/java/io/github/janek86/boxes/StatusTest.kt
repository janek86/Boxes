package io.github.janek86.boxes

import io.github.janek86.boxes.data.Item
import io.github.janek86.boxes.domain.FINISHED_LIST
import io.github.janek86.boxes.domain.SearchableItem
import io.github.janek86.boxes.domain.Status
import io.github.janek86.boxes.domain.formatPrice
import io.github.janek86.boxes.domain.parsePrice
import io.github.janek86.boxes.domain.priceText
import io.github.janek86.boxes.domain.search
import io.github.janek86.boxes.domain.statusLists
import io.github.janek86.boxes.domain.totalPrice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StatusTest {
    private fun item(name: String, status: String, price: Long? = null) =
        Item(name, "h", "box", name, "", 1, status, price, "PLN", null, "other", null, null, emptyList(), "", null)

    @Test fun pricesAreReadPolishStyle() {
        assertEquals(2500L, parsePrice("25"))
        assertEquals(1250L, parsePrice("12,5"))
        assertEquals(1250L, parsePrice("12.50"))
        assertEquals(120000L, parsePrice("1 200,00"))
        assertEquals(0L, parsePrice("0"))
        assertNull(parsePrice(""))
        assertNull(parsePrice("12,505"))
        assertNull(parsePrice("12,"))
        assertNull(parsePrice("abc"))
        assertNull(parsePrice("99999999999"))
    }

    @Test fun pricesAreShownPolishStyle() {
        assertEquals("25", formatPrice(2500))
        assertEquals("12,50", formatPrice(1250))
        assertEquals("1 200", formatPrice(120000))
        assertEquals("0,05", formatPrice(5))
        assertEquals("1200,50", priceText(120050))
        assertEquals("", priceText(null))
    }

    @Test fun listsGroupByStatus() {
        val items = listOf(
            item("Rower", Status.FOR_SALE, 30000), item("Łyżwy", Status.FOR_SALE), item("Kask", Status.FOR_SALE, 5000),
            item("Książka", Status.LENT), item("Wózek", Status.SOLD, 20000), item("Fotel", Status.DISCARDED),
            item("Lampa", Status.KEEP),
        )
        val lists = statusLists(items)
        assertEquals(listOf("Kask", "Łyżwy", "Rower"), lists.getValue(Status.FOR_SALE).map { it.name })
        assertEquals(emptyList<Item>(), lists.getValue(Status.TO_GIVE))
        assertEquals(listOf("Książka"), lists.getValue(Status.LENT).map { it.name })
        assertEquals(listOf("Fotel", "Wózek"), lists.getValue(FINISHED_LIST).map { it.name })
        assertEquals(35000L, totalPrice(lists.getValue(Status.FOR_SALE)))
    }

    @Test fun searchHidesFinishedUnlessAsked() {
        val items = listOf(item("Wózek spacerowy", Status.SOLD), item("Wózek na zakupy", Status.FOR_SALE))
            .map(::SearchableItem)
        assertEquals(listOf("Wózek na zakupy"), search(items, emptyList(), "wozek", emptySet()).items.map { it.name })
        assertEquals(2, search(items, emptyList(), "wozek", emptySet(), includeFinished = true).items.size)
    }
}
