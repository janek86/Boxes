package io.github.janek86.boxes.domain

/** Limits checked again by the server. */
const val MAX_TAGS = 30
const val MAX_TAG_LENGTH = 40

/** One tag as stored: single spaces, no spaces around, at most [MAX_TAG_LENGTH] characters. */
fun cleanTag(text: String): String = text.trim().replace(Regex("\\s+"), " ").take(MAX_TAG_LENGTH).trim()

/** Adds [tag] unless it is empty, already there (ignoring letter case) or over the limit. */
fun List<String>.withTag(tag: String): List<String> {
    val clean = cleanTag(tag)
    return if (clean.isEmpty() || size >= MAX_TAGS || any { it.equals(clean, ignoreCase = true) }) this
    else this + clean
}

fun List<String>.withoutTag(tag: String): List<String> = filterNot { it.equals(tag, ignoreCase = true) }

fun List<String>.toggle(tag: String): List<String> =
    if (any { it.equals(tag, ignoreCase = true) }) withoutTag(tag) else withTag(tag)

/** Tags used elsewhere in the household that start a word like [typed], most used first. */
fun suggestTags(used: List<List<String>>, typed: String, chosen: List<String>, limit: Int = 8): List<String> {
    val query = cleanTag(typed)
    if (query.isEmpty()) return emptyList()
    return used.flatten()
        .groupingBy { it }.eachCount()
        .filterKeys { tag ->
            val matches = tag.startsWith(query, ignoreCase = true) ||
                tag.split(' ').any { it.startsWith(query, ignoreCase = true) }
            matches && chosen.none { it.equals(tag, ignoreCase = true) }
        }
        .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .take(limit)
        .map { it.key }
}
