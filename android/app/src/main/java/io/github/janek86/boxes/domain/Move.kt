package io.github.janek86.boxes.domain

import io.github.janek86.boxes.data.Place

data class MoveTarget(val place: Place, val path: String)

/**
 * Places where something can be moved, sorted by their path: every place except [current], where
 * it already is, and, when a place is being moved, except [moving] itself and everything inside it.
 */
fun moveTargets(places: List<Place>, moving: String?, current: String?): List<MoveTarget> {
    val excluded = HashSet<String>()
    if (moving != null) {
        val children = places.groupBy { it.parentId }
        val queue = ArrayDeque(listOf(moving))
        while (queue.isNotEmpty()) {
            val id = queue.removeFirst()
            // add() is false for a place already seen, so a loop in a half-synced copy ends.
            if (excluded.add(id)) children[id].orEmpty().forEach { queue.addLast(it.id) }
        }
    }
    val paths = placePaths(places)
    return places
        .filter { it.id !in excluded && it.id != current }
        .map { MoveTarget(it, paths.getValue(it.id)) }
        .sortedBy { fold(it.path) }
}

/** Targets whose path contains every typed word, ignoring case and Polish letters. */
fun List<MoveTarget>.matching(query: String): List<MoveTarget> {
    val words = fold(query).split(' ').filter(String::isNotEmpty)
    return if (words.isEmpty()) this else filter { target -> fold(target.path).let { path -> words.all { it in path } } }
}
