package au.aidan.norishcompanion.data

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private val webLink = Regex(
    """(?i)(?<![\p{L}\d])https?://[^\s\p{Z}\p{Cc}\u200B<>"“”‘’`\\]+"""
)
private val adjacentLinks = Regex("""(?i)(?:[,;]|\)\[[^\]]*\]\()(?=https?://)""")

fun extractLinks(text: String): List<String> = webLink.findAll(text)
    .flatMap { it.value.split(adjacentLinks) }
    .map { trimProse(it) }
    .filter { candidate ->
        val parsed = candidate.toHttpUrlOrNull()
        parsed != null &&
            parsed.username.isEmpty() &&
            parsed.password.isEmpty() &&
            !candidate.substringAfter("://").startsWith('/')
    }
    .distinct()
    .toList()

private fun trimProse(link: String): String {
    // Keep parentheses that are part of the path, e.g. /soup_(vegan).
    var parentheses = 0
    var brackets = 0
    var braces = 0
    for (char in link) {
        when (char) {
            '(' -> parentheses++
            ')' -> parentheses--
            '[' -> brackets++
            ']' -> brackets--
            '{' -> braces++
            '}' -> braces--
        }
    }
    return link.trimEnd {
        when (it) {
            ')' -> parentheses++ < 0
            ']' -> brackets++ < 0
            '}' -> braces++ < 0
            else -> it in ".,;:!?'…。，！"
        }
    }
}
