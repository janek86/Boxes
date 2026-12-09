package io.github.janek86.boxes

import io.github.janek86.boxes.data.BookInfo
import io.github.janek86.boxes.data.parseBn
import io.github.janek86.boxes.data.parseGoogleBooks
import io.github.janek86.boxes.data.parseOpenLibrary
import io.github.janek86.boxes.domain.isbn13
import io.github.janek86.boxes.domain.suggestTags
import io.github.janek86.boxes.domain.toggle
import io.github.janek86.boxes.domain.withTag
import io.github.janek86.boxes.ui.storedBarcode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BooksAndTagsTest {
    @Test fun isbnFromBarcodeAndOlderForms() {
        assertEquals("9788375780635", isbn13("9788375780635"))
        assertEquals("9788375780635", isbn13("978-83-7578-063-5"))
        assertEquals("9780306406157", isbn13("0-306-40615-2"))
        assertEquals("9780804429573", isbn13("0-8044-2957-x"))
        assertNull("wrong check digit", isbn13("9788375780636"))
        assertNull("a product, not a book", isbn13("5901234123457"))
        assertNull(isbn13("123"))
    }

    @Test fun barcodeIsStoredAsIsbn13OrAsTyped() {
        assertEquals("9780306406157", storedBarcode("0-306-40615-2"))
        assertEquals("5901234123457", storedBarcode("5901234123457"))
        assertNull(storedBarcode(" "))
    }

    @Test fun tagsAreCleanAndUnique() {
        assertEquals(listOf("dla chłopca"), emptyList<String>().withTag("  dla   chłopca "))
        assertEquals(listOf("M"), listOf("M").withTag("m"))
        assertEquals(emptyList<String>(), listOf("M").toggle("m"))
        assertEquals(listOf("a"), listOf("a").withTag(" "))
        assertEquals(30, (1..40).fold(emptyList<String>()) { tags, n -> tags.withTag("t$n") }.size)
    }

    @Test fun suggestionsComeFromUsedTags() {
        val used = listOf(listOf("rozmiar 128", "zimowe"), listOf("rozmiar 128", "rozmiar 134"), listOf("zielone"))
        assertEquals(listOf("rozmiar 128", "rozmiar 134"), suggestTags(used, "roz", emptyList()))
        assertEquals(listOf("rozmiar 134"), suggestTags(used, "13", emptyList()))
        assertEquals(listOf("zielone", "zimowe"), suggestTags(used, "Z", emptyList()))
        assertEquals(listOf("rozmiar 134"), suggestTags(used, "roz", listOf("Rozmiar 128")))
        assertEquals(emptyList<String>(), suggestTags(used, " ", emptyList()))
    }

    @Test fun nationalLibraryRecord() {
        val body = """
            {"nextPage":"","bibs":[
              {"publicationYear":"2014","marc":{"fields":[
                {"020":{"subfields":[{"z":"9788375780710"},{"q":"t. 1-8"}]}}]}},
              {"publicationYear":"2014","marc":{"fields":[
                {"020":{"subfields":[{"a":"9788375780635"},{"q":"(oprawa miękka)"}]}},
                {"100":{"subfields":[{"a":"Sapkowski, Andrzej"},{"d":"(1948- )"}]}},
                {"245":{"subfields":[{"a":"Ostatnie życzenie /"},{"c":"Andrzej Sapkowski ; przeł. Nikt."}]}},
                {"260":{"subfields":[{"a":"Warszawa :"},{"b":"SuperNOWA,"},{"c":"copyright 2014."}]}}]}}]}
        """
        assertEquals(
            BookInfo("Ostatnie życzenie", "Andrzej Sapkowski", "SuperNOWA", "2014"),
            parseBn(body, "9788375780635"),
        )
        assertNull(parseBn("""{"nextPage":"","bibs":[]}""", "9788375780635"))
    }

    @Test fun nationalLibraryWithoutStatementUsesMainAuthor() {
        val body = """{"bibs":[{"marc":{"fields":[
            {"100":{"subfields":[{"a":"Lem, Stanisław"}]}},
            {"245":{"subfields":[{"a":"Solaris :"},{"b":"powieść."}]}}]}}]}"""
        assertEquals(BookInfo("Solaris: powieść", "Stanisław Lem", null, null), parseBn(body, "1"))
    }

    @Test fun openLibraryRecord() {
        // "ż" arrives as "z" with a combining dot and must become one character.
        val body = """{"ISBN:9788375780635": {"title": "Ostatnie życzenie",
            "authors": [{"name": "Andrzej Sapkowski"}], "publishers": [{"name": "SuperNOWA"}],
            "publish_date": "May 2014"}}"""
        assertEquals(
            BookInfo("Ostatnie życzenie", "Andrzej Sapkowski", "SuperNOWA", "2014"),
            parseOpenLibrary(body),
        )
        assertNull(parseOpenLibrary("{}"))
    }

    @Test fun googleBooksRecord() {
        val body = """{"items":[{"volumeInfo":{"title":"Solaris","authors":["Stanisław Lem","X"],
            "publisher":"Wydawnictwo Literackie","publishedDate":"2012-05-01"}}]}"""
        assertEquals(
            BookInfo("Solaris", "Stanisław Lem, X", "Wydawnictwo Literackie", "2012"),
            parseGoogleBooks(body),
        )
        assertNull(parseGoogleBooks("""{"error":{"code":429}}"""))
    }
}
