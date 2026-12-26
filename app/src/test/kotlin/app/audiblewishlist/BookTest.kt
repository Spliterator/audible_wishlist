package app.audiblewishlist

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

/** Expected values were read off the recorded reply by eye. */
class BookTest {
    private fun book(title: String) = recordedBooks.single { it.title == title }

    @Test fun `reads the details of a book`() {
        val book = book("Paper Engines")
        assertEquals(listOf("Nora Vance"), book.authors)
        assertEquals(listOf("Nora Vance"), book.narrators)
        assertEquals(1349, book.price)
        assertEquals(1575, book.listPrice)
        assertEquals(4.463, book.rating!!, 0.001)
        assertEquals(1267, book.ratings)
        assertEquals(3.9, book.goodreads!!, 0.001)
        assertEquals(19346, book.goodreadsRatings)
        assertEquals(279, book.minutes)
        assertNull(book.series)
        assertFalse(book.plus || book.owned)
        assertTrue(book.buyable)
    }

    @Test fun `tells Plus, leaving Plus, owned and not for sale apart`() {
        book("Tin Moon").let { assertTrue(it.plus); assertNull(it.plusUntil) }
        book("The Curious Mind").let { assertTrue(it.plus); assertEquals("2026-12-31", it.plusUntil) }
        book("Ember Crown").let { assertTrue(it.owned); assertFalse(it.plus) }
        book("Plain Words").let { assertFalse(it.buyable); assertNull(it.price) }
    }

    @Test fun `series and franchise`() {
        book("Nine Hundred Suns").let { assertEquals(listOf("The Iron Schism", "12", "Warhammer"), listOf(it.series, it.number, it.franchise)) }
        // Audible lists "The Saltglass Sequence" first, but calls it Saltglass.
        book("Saltglass").let { assertEquals(listOf("Saltglass", "1", "Saltglass"), listOf(it.series, it.number, it.franchise)) }
        book("Deep Stair").let { assertEquals(listOf("The Stairwell Saga", "1", "The Stairwell Saga"), listOf(it.series, it.number, it.franchise)) }
    }

    @Test fun `a book with almost nothing filled in still reads`() {
        val book = readBook(buildJsonObject { put("asin", "X"); put("title", "Bare"); put("price", JsonNull); put("rating", JsonNull); put("series", JsonNull) })
        assertEquals(Book("X", "Bare"), book)
    }

    @Test fun `descriptions lose their HTML but keep words and lines`() {
        assertEquals("One line.\nAnd & another.", plainText("<p>One <i>line</i>.</p> <p class=\"x\">And &amp; another.</p>"))
        assertEquals("a\nb", plainText("a<br />b"))
        assertEquals("It’s “fine” — é…", plainText("It&#8217;s &ldquo;fine&rdquo; &mdash; &#xE9;&hellip;"))
        assertEquals("1 < 2 > 0, R&D, &unknown;", plainText("1 < 2 > 0, R&D, &unknown;"))
        assertEquals("&lt;", plainText("&amp;lt;"))
        assertEquals("Cut off", plainText("Cut off <i"))
    }

    @Test fun `money and length`() {
        assertEquals("$13.05", money(1305))
        assertEquals("$1,000.00", money(100000))
        assertEquals("4 h 39 min", length(279))
    }

    @Test fun `typed amounts`() {
        assertEquals(7.5, amount(" 7.50")!!, 0.0)
        assertEquals(7.5, amount("7,5")!!, 0.0)
        for (bad in listOf("", "0", "-3", "abc", "NaN", "99999")) assertNull(bad, amount(bad))
    }
}
