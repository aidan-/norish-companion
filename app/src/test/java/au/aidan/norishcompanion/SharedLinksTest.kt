package au.aidan.norishcompanion

import au.aidan.norishcompanion.data.extractLinks
import org.junit.Assert.assertEquals
import org.junit.Test

class SharedLinksTest {
    @Test
    fun separatesMarkdownAndInvisibleChatBoundaries() {
        val a = "https://example.org/soup_(spicy)"
        val b = "https://example.org/bread"
        assertEquals(listOf(a, b), extractLinks("[soup]($a)[bread]($b)"))
        assertEquals(listOf(a, b), extractLinks("$a\u200B$b"))
    }

    @Test
    fun preservesQueriesAndBalancedParenthesesInOrder() {
        val first = "https://example.org/pasta_(quick)?a=x%20y&b=2#steps"
        val second = "http://host:8080/recipe"
        val text = "Dinner ($first).\nAlso: <$second> or $first!"
        assertEquals(listOf(first, second), extractLinks(text))
    }

    @Test
    fun separatesAdjacentLinks() {
        val links = listOf("HTTPS://example.org/a", "https://example.org/b")
        assertEquals(links, extractLinks(links.joinToString(",")))
    }

    @Test
    fun skipsNonWebMalformedAndCredentialLinks() {
        val text = "example.org ftp://example.org https:///bad https://user:pass@host http://"
        assertEquals(emptyList<String>(), extractLinks(text))
    }
}
