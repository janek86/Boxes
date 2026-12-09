package io.github.janek86.boxes.domain

/**
 * The ISBN in [text] as 13 digits, or null when it is not a valid ISBN. Accepts ISBN-13 (the
 * barcode on the back cover) and the older ISBN-10, with or without hyphens and spaces.
 */
fun isbn13(text: String): String? {
    val code = text.filter { it.isDigit() || it == 'X' || it == 'x' }.uppercase()
    return when {
        code.length == 13 && code.all(Char::isDigit) && (code.startsWith("978") || code.startsWith("979")) ->
            code.takeIf { checkDigit13(it.take(12)) == it.last() }
        code.length == 10 && code.take(9).all(Char::isDigit) -> {
            val sum = code.take(9).mapIndexed { i, c -> (10 - i) * c.digitToInt() }.sum()
            val check = (11 - sum % 11) % 11
            val expected = if (check == 10) 'X' else '0' + check
            if (code.last() != expected) null else "978" + code.take(9) + checkDigit13("978" + code.take(9))
        }
        else -> null
    }
}

private fun checkDigit13(first12: String): Char {
    val sum = first12.mapIndexed { i, c -> c.digitToInt() * if (i % 2 == 0) 1 else 3 }.sum()
    return '0' + (10 - sum % 10) % 10
}
