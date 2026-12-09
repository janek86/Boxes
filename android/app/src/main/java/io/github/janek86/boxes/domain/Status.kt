package io.github.janek86.boxes.domain

import io.github.janek86.boxes.data.Item

/** Item statuses as the server names them. */
object Status {
    const val KEEP = "keep"
    const val FOR_SALE = "for_sale"
    const val TO_GIVE = "to_give"
    const val LENT = "lent"
    const val SOLD = "sold"
    const val GIVEN = "given"
    const val DISCARDED = "discarded"

    /** No longer at home: kept in the catalogue as history, hidden from everyday lists. */
    val finished = setOf(SOLD, GIVEN, DISCARDED)

    fun hasPrice(status: String) = status == FOR_SALE || status == SOLD
}

/**
 * Price typed by the user in grosze: "12", "12,5", "12.50" and "1 200,00" are fine.
 * Null for an empty or invalid text, more than two decimals, or over a billion złoty.
 */
fun parsePrice(text: String): Long? {
    val clean = text.replace(Regex("\\s"), "").replace(',', '.')
    val match = Regex("^(\\d{1,10})(?:\\.(\\d{1,2}))?$").find(clean) ?: return null
    val whole = match.groupValues[1].toLong()
    val fraction = match.groupValues[2].padEnd(2, '0').toLong()
    return (whole * 100 + fraction).takeIf { it <= 100_000_000_000L }
}

/** "12", "12,50" or "1 200": the number part of a price in złoty, Polish style. */
fun formatPrice(minor: Long): String {
    val whole = (minor / 100).toString().reversed().chunked(3).joinToString("\u00A0").reversed()
    val fraction = minor % 100
    return if (fraction == 0L) whole else "$whole,${fraction.toString().padStart(2, '0')}"
}

/** The price as typed back into the form, without thousands spaces. */
fun priceText(minor: Long?): String = minor?.let { formatPrice(it).replace("\u00A0", "") }.orEmpty()

/** The lists on the "for sale / to give" screen, in tab order. */
const val FINISHED_LIST = "finished"
val statusListKeys = listOf(Status.FOR_SALE, Status.TO_GIVE, Status.LENT, FINISHED_LIST)

/** Items of each list, alphabetically, ignoring case and Polish letters. */
fun statusLists(items: List<Item>): Map<String, List<Item>> {
    val sorted = items.sortedBy { fold(it.name) }
    return statusListKeys.associateWith { key ->
        sorted.filter { if (key == FINISHED_LIST) it.status in Status.finished else it.status == key }
    }
}

/** Sum of the prices that are set, in grosze. */
fun totalPrice(items: List<Item>): Long = items.sumOf { it.priceMinor ?: 0L }
