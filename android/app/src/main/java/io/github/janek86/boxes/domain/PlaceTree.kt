package io.github.janek86.boxes.domain

import io.github.janek86.boxes.data.Place

/** Places from the top of the house down to [id], e.g. cellar, shelf, box. */
fun List<Place>.pathTo(id: String?): List<Place> {
    val byId = associateBy { it.id }
    val path = ArrayDeque<Place>()
    var current = id?.let(byId::get)
    // The server forbids loops, but a half-synced copy must not hang the screen.
    while (current != null && current !in path) {
        path.addFirst(current)
        current = current.parentId?.let(byId::get)
    }
    return path
}
