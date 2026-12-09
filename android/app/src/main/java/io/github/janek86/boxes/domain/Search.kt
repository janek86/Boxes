package io.github.janek86.boxes.domain

import io.github.janek86.boxes.data.Item
import io.github.janek86.boxes.data.Place
import java.text.Normalizer

/**
 * Text for comparing: lower case, without Polish and other accents, single spaces.
 * "Żółta Łódka" becomes "zolta lodka", so typing without Polish letters still finds it.
 */
fun fold(text: String): String = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
    .replace(Regex("\\p{Mn}+"), "")
    .replace('ł', 'l')
    .replace(Regex("\\s+"), " ")
    .trim()

/** An item prepared once for many searches. */
class SearchableItem(val item: Item) {
    val name = fold(item.name)
    val text = fold(listOfNotNull(item.name, item.author, item.description, item.barcode).joinToString(" ") +
        " " + item.tags.joinToString(" "))
    val tags = item.tags.map(::fold).toSet()
}

data class SearchResult(val places: List<Place>, val items: List<Item>)

/**
 * Items that contain every typed word (anywhere, also inside a word) and carry every chosen tag,
 * and places whose name contains every word. Name matches come first, then alphabetical order.
 */
fun search(
    items: List<SearchableItem>,
    places: List<Place>,
    query: String,
    tags: Set<String>,
    includeFinished: Boolean = false,
): SearchResult {
    val words = fold(query).split(' ').filter(String::isNotEmpty)
    val chosen = tags.map(::fold).toSet()
    if (words.isEmpty() && chosen.isEmpty()) return SearchResult(emptyList(), emptyList())
    // Digits of an ISBN typed with hyphens still find the stored 13 digits.
    val isbn = isbn13(query)

    val foundItems = items
        .filter { includeFinished || it.item.status !in Status.finished }
        .filter { it.tags.containsAll(chosen) }
        .filter { candidate -> words.all { it in candidate.text } || (isbn != null && candidate.item.barcode == isbn) }
        .sortedWith(
            compareByDescending<SearchableItem> { candidate -> words.isNotEmpty() && candidate.name.startsWith(words.first()) }
                .thenByDescending { candidate -> words.all { it in candidate.name } }
                .thenBy { it.name },
        )
        .map { it.item }
    // Places have no tags, so a tag filter shows only items.
    val foundPlaces = if (chosen.isNotEmpty() || words.isEmpty()) emptyList() else places
        .filter { place -> fold(place.name).let { name -> words.all { it in name } } }
        .sortedBy { fold(it.name) }
    return SearchResult(foundPlaces, foundItems)
}

/** Tags of the household, most used first, for the filter chips. */
fun popularTags(items: List<Item>, limit: Int = 20): List<String> = items
    .flatMap { it.tags }
    .groupingBy { it }.eachCount()
    .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { fold(it.key) })
    .take(limit)
    .map { it.key }

/** "Piwnica › Regał › Karton 7" for every place, computed once for a list of results. */
fun placePaths(places: List<Place>): Map<String, String> {
    val byId = places.associateBy { it.id }
    return places.associate { place ->
        val names = ArrayDeque<String>()
        val seen = HashSet<String>()
        var current: Place? = place
        // The server forbids loops, but a half-synced copy must not hang the screen.
        while (current != null && seen.add(current.id)) {
            names.addFirst(current.name)
            current = current.parentId?.let(byId::get)
        }
        place.id to names.joinToString(" › ")
    }
}
