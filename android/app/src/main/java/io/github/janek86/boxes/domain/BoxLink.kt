package io.github.janek86.boxes.domain

import io.github.janek86.boxes.BuildConfig

/** Characters of a box code, as the server draws them: no 0/O and no 1/I. */
private val boxCode = Regex("[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{12}")

/** The address in a box's QR label, e.g. https://boxes.atsorin.com/b/K7XM2P9QRT4A. */
fun boxLink(code: String, host: String = BuildConfig.BOX_LINK_HOST) = "https://$host/b/$code"

/**
 * The box code in a scanned QR label, or null when it is not a Boxes label. Accepts the link with
 * or without "https://" and a bare code, so labels keep working when scanned inside the app.
 */
fun boxCodeFrom(scanned: String, host: String = BuildConfig.BOX_LINK_HOST): String? {
    val text = scanned.trim()
    if (boxCode.matches(text.uppercase())) return text.uppercase()
    val link = Regex("^(https?://)?${Regex.escape(host)}/b/([A-Za-z0-9]+)/?$", RegexOption.IGNORE_CASE)
    val code = link.find(text)?.groupValues?.get(2)?.uppercase() ?: return null
    return code.takeIf(boxCode::matches)
}
