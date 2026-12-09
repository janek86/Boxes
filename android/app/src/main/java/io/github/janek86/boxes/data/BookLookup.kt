package io.github.janek86.boxes.data

import android.util.Log
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import java.io.IOException
import java.text.Normalizer
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

data class BookInfo(val title: String, val author: String?, val publisher: String?, val year: String?)

/** No source knew this ISBN. */
class BookNotFoundException : Exception()

/**
 * Finds a book by ISBN in public catalogues, Polish first: the National Library (BN) knows almost
 * every Polish book, Open Library and Google Books fill in foreign ones. Google Books without an
 * API key often refuses with "quota exceeded", so it is asked last.
 */
class BookLookup(
    private val http: HttpClient = HttpClient(OkHttp) {
        install(HttpTimeout) { requestTimeoutMillis = 10_000 }
        defaultRequest { headers.append(HttpHeaders.UserAgent, "Boxes-Android (home inventory app)") }
    },
) {
    suspend fun find(isbn: String): BookInfo {
        var failures = 0
        for ((url, parse) in sources(isbn)) {
            try {
                val response = http.get(url)
                if (!response.status.isSuccess()) throw IOException("HTTP ${response.status.value}")
                parse(response.bodyAsText())?.let { return it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Boxes", "Book source failed: ${e.javaClass.simpleName}")
                failures++
            }
        }
        // Only when every source failed is it the connection; otherwise the book is unknown.
        throw if (failures == SOURCE_COUNT) IOException("no book source reachable") else BookNotFoundException()
    }

    private fun sources(isbn: String): List<Pair<String, (String) -> BookInfo?>> = listOf(
        "https://data.bn.org.pl/api/institutions/bibs.json?isbnIssn=$isbn&limit=5" to { parseBn(it, isbn) },
        "https://openlibrary.org/api/books?bibkeys=ISBN:$isbn&format=json&jscmd=data" to ::parseOpenLibrary,
        "https://www.googleapis.com/books/v1/volumes?q=isbn:$isbn" to ::parseGoogleBooks,
    )

    private companion object {
        const val SOURCE_COUNT = 3
    }
}

private val json = Json { ignoreUnknownKeys = true }

/** BN sends MARC 21 records: 245 is the title page, 260/264 the publication, 100 the main author. */
fun parseBn(body: String, isbn: String): BookInfo? {
    val bibs = json.parseToJsonElement(body).obj?.get("bibs")?.array ?: return null
    val records = bibs.mapNotNull { bib -> bib.obj?.get("marc")?.obj?.get("fields")?.array?.let { bib to it } }
    // A search also finds sets that list this ISBN among others; prefer the book's own record.
    val (bib, fields) = records.firstOrNull { (_, fields) ->
        fields.subfields("020", 'a').any { it.filter(Char::isDigit).startsWith(isbn) }
    } ?: records.firstOrNull() ?: return null

    val title = listOfNotNull(fields.subfields("245", 'a').firstOrNull(), fields.subfields("245", 'b').firstOrNull())
        .map(::trimMarc).filter(String::isNotEmpty).joinToString(": ")
    if (title.isEmpty()) return null
    val statement = fields.subfields("245", 'c').firstOrNull()?.substringBefore(" ; ")?.let(::trimMarc)
    val mainAuthor = fields.subfields("100", 'a').firstOrNull()?.let(::trimMarc)?.let { name ->
        // "Sapkowski, Andrzej" -> "Andrzej Sapkowski"
        name.split(", ", limit = 2).let { if (it.size == 2) "${it[1]} ${it[0]}" else name }
    }
    val publisher = (fields.subfields("264", 'b') + fields.subfields("260", 'b')).firstOrNull()?.let(::trimMarc)
    val year = bib.obj?.get("publicationYear")?.text?.takeIf { it.isNotBlank() }
    return BookInfo(clean(title), statement?.takeIf { it.isNotEmpty() }?.let(::clean) ?: mainAuthor?.let(::clean),
        publisher?.let(::clean), year)
}

fun parseOpenLibrary(body: String): BookInfo? {
    val book = json.parseToJsonElement(body).obj?.values?.firstOrNull()?.obj ?: return null
    val title = listOfNotNull(book["title"]?.text, book["subtitle"]?.text)
        .filter(String::isNotBlank).joinToString(": ").takeIf { it.isNotEmpty() } ?: return null
    return BookInfo(
        title = clean(title),
        author = book["authors"]?.array?.mapNotNull { it.obj?.get("name")?.text }?.joinToString(", ")
            ?.takeIf { it.isNotEmpty() }?.let(::clean),
        publisher = book["publishers"]?.array?.firstOrNull()?.obj?.get("name")?.text?.let(::clean),
        year = book["publish_date"]?.text?.let { Regex("\\d{4}").find(it)?.value },
    )
}

fun parseGoogleBooks(body: String): BookInfo? {
    val info = json.parseToJsonElement(body).obj?.get("items")?.array?.firstOrNull()
        ?.obj?.get("volumeInfo")?.obj ?: return null
    val title = listOfNotNull(info["title"]?.text, info["subtitle"]?.text)
        .filter(String::isNotBlank).joinToString(": ").takeIf { it.isNotEmpty() } ?: return null
    return BookInfo(
        title = clean(title),
        author = info["authors"]?.array?.mapNotNull { it.text }?.joinToString(", ")?.takeIf { it.isNotEmpty() }
            ?.let(::clean),
        publisher = info["publisher"]?.text?.let(::clean),
        year = info["publishedDate"]?.text?.take(4)?.takeIf { it.all(Char::isDigit) && it.length == 4 },
    )
}

/** All values of one subfield in the MARC fields with [tag]. */
private fun JsonArray.subfields(tag: String, code: Char): List<String> = mapNotNull { it.obj?.get(tag)?.obj }
    .flatMap { field -> field["subfields"]?.array.orEmpty() }
    .mapNotNull { it.obj?.get(code.toString())?.text }

/** MARC ends parts with the punctuation that joins them to the next one, e.g. "Title /". */
private fun trimMarc(text: String) = text.trim().trimEnd('/', ':', ';', ',', '.', '=', ' ').trim()

/** Some catalogues send "ż" as "z" plus a dot; the server and search expect one character. */
private fun clean(text: String) = Normalizer.normalize(text, Normalizer.Form.NFC).trim().take(200)

private val JsonElement.obj get() = this as? JsonObject
private val JsonElement.array get() = this as? JsonArray
private val JsonElement.text get() = (this as? JsonPrimitive)?.contentOrNull
