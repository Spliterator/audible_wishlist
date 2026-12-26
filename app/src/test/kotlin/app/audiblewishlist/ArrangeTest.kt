package app.audiblewishlist

import org.junit.Assert.*
import org.junit.Test

class ArrangeTest {
    private fun ids(groups: List<Group>) = groups.joinToString(" | ") { group -> (group.name?.plus(": ") ?: "") + group.books.joinToString(" ") { it.asin } }
    private val books = listOf(
        Book("a", "Apple", price = 900, rating = 4.5, ratings = 10, minutes = 60, added = "2024", authors = listOf("Ann"), narrators = listOf("Kim", "Lee", "Max")),
        Book("b", "Berry", price = null, rating = null, minutes = null, added = "2026", authors = listOf("Bob"), narrators = listOf("Lee")),
        Book("c", "Cherry", price = 500, rating = 4.5, ratings = 99, minutes = 600, added = "2025", authors = listOf("Ann"), narrators = listOf("Zoe")),
    )

    @Test fun `added runs newest first, and turns around`() {
        assertEquals("b c a", ids(arrange(books, Sort.Added)))
        assertEquals("a c b", ids(arrange(books, Sort.Added, flipped = true)))
    }

    @Test fun `books without the value come last both ways`() {
        assertEquals("c a b", ids(arrange(books, Sort.Price)))
        assertEquals("a c b", ids(arrange(books, Sort.Price, flipped = true)))
        assertEquals("c a b", ids(arrange(books, Sort.Length)))
    }

    @Test fun `equal ratings put the more rated book first`() = assertEquals("c a b", ids(arrange(books, Sort.Audible)))

    @Test fun `a book with several narrators goes under the one with the most books`() {
        assertEquals("Lee: a b | Zoe: c", ids(arrange(books, Sort.Narrator)))
    }

    @Test fun `groups run by size, or by name`() {
        val more = books + Book("d", "Date", authors = listOf("Bob")) + Book("e", "Elder", authors = listOf("Bob"))
        assertEquals("Bob: b d e | Ann: a c", ids(arrange(more, Sort.Author)))
        assertEquals("Ann: a c | Bob: b d e", ids(arrange(more, Sort.Author, flipped = true)))
    }

    @Test fun `franchise keeps series together in book order, and loners last`() {
        fun book(id: String, series: String?, number: String?) = Book(id, id, series = series, number = number, franchise = series?.let { "Warhammer" })
        val shelf = listOf(book("x", null, null), book("y", null, null), book("z", null, null), book("h12", "Heresy", "12"), book("h2", "Heresy", "2"), book("g13", "Ghosts", "13"), book("h", "Heresy", null))
        assertEquals("Warhammer: g13 h2 h12 h | Not in a series: x y z", ids(arrange(shelf, Sort.Franchise)))
    }

    @Test fun `search looks at every word, in any field`() {
        assertEquals("a", ids(arrange(books, Sort.Added, query = "ann  KIM")))
        assertEquals("", ids(arrange(books, Sort.Added, query = "ann bob")))
    }
}
