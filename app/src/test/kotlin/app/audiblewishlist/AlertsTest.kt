package app.audiblewishlist

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class AlertsTest {
    private val day: LocalDate = LocalDate.parse("2026-12-26")
    private fun book(price: Int? = 1500, plus: Boolean = false, until: String? = null, buyable: Boolean = true, owned: Boolean = false) =
        Book("a", "Saltglass", price = price, plus = plus, plusUntil = until, buyable = buyable, owned = owned)
    private fun Shelf.next(book: Book, on: LocalDate = day) = take(listOf(book), on, 0)
    private fun news(shelf: Shelf, book: Book) = shelf.next(book).second.map { it.text }
    private fun shelf(book: Book = book(), rules: Rules = Rules(), targets: Map<String, Int> = emptyMap()) = Shelf(rules = rules, targets = targets).next(book).first

    @Test fun `the first look brings no price or Plus news`() {
        assertEquals(emptyList<Alert>(), Shelf().next(book(price = 100, plus = true)).second)
    }

    @Test fun `a price that reaches the limit is told once`() {
        val before = shelf(rules = Rules(belowCredit = false, priceAtMost = 800, dropPercent = null))
        assertEquals(emptyList<String>(), news(before, book(801)))
        val (after, alerts) = before.next(book(800))
        assertEquals(listOf("$8.00, was $15.00"), alerts.map { it.text })
        assertEquals(emptyList<String>(), news(after, book(700)))
    }

    @Test fun `a big drop counts above the limit too`() {
        val before = shelf(book(3000), Rules(belowCredit = false, priceAtMost = null, dropPercent = 30))
        assertEquals(emptyList<String>(), news(before, book(2101)))
        assertEquals(listOf("$21.00, was $30.00"), news(before, book(2100)))
    }

    @Test fun `a book's own limit replaces the general one`() {
        val rules = Rules(priceAtMost = 800, dropPercent = null)
        assertEquals(listOf("$11.00, was $15.00"), news(shelf(rules = rules, targets = mapOf("a" to 1200)), book(1100)))
        assertEquals(emptyList<String>(), news(shelf(rules = rules, targets = mapOf("a" to 500)), book(700)))
    }

    @Test fun `a price that falls below a credit is told once`() {
        val before = shelf(book(1600), Rules(priceAtMost = null, dropPercent = null))
        assertEquals(emptyList<String>(), news(before, book(1495)))
        val (after, alerts) = before.next(book(1494))
        assertEquals(listOf("$14.94, was $16.00, now less than a credit"), alerts.map { it.text })
        assertEquals(emptyList<String>(), news(after, book(1300)))
        assertEquals(emptyList<String>(), news(before.copy(rules = before.rules.copy(belowCredit = false)), book(1494)))
        assertEquals(emptyList<String>(), news(before.copy(targets = mapOf("a" to 1000)), book(1494)))
    }

    @Test fun `my own credit price comes first, then the plan's, then the usual one`() {
        fun under(shelf: Shelf, price: Int?) = shelf.underCredit(book(price))
        assertTrue(under(Shelf(), 1494)); assertFalse(under(Shelf(), 1495))
        assertTrue(under(Shelf(planCredit = 1246), 1245)); assertFalse(under(Shelf(planCredit = 1246), 1246))
        assertTrue(under(Shelf(planCredit = 1495, ownCredit = 1000), 999)); assertFalse(under(Shelf(planCredit = 1495, ownCredit = 1000), 1000))
        assertFalse(under(Shelf(), null))
        assertFalse(Shelf().underCredit(book(100, owned = true)))
    }

    @Test fun `a sale after a gap without a price still counts`() {
        val gone = shelf().next(book(price = null, buyable = false)).first
        assertEquals(listOf("$5.00, was $15.00, now less than a credit. Can be bought again"), news(gone, book(500)))
    }

    @Test fun `joining Plus`() {
        assertEquals(listOf("Now included in Plus"), news(shelf(), book(plus = true)))
        assertEquals(emptyList<String>(), news(shelf(rules = Rules(joinsPlus = false)), book(plus = true)))
    }

    @Test fun `leaving Plus is told once, within 14 days, and again for a new date`() {
        val leaving = book(plus = true, until = "2026-12-31")
        val (told, alerts) = Shelf().next(leaving)
        assertEquals(listOf("Leaves Plus after Dec 31"), alerts.map { it.text })
        assertEquals(emptyList<String>(), news(told, leaving))
        assertEquals(1, told.next(book(plus = true, until = "2027-01-05")).second.size)
        assertEquals(0, Shelf().next(book(plus = true, until = "2027-01-10")).second.size)
        assertEquals(1, Shelf().next(book(plus = true, until = "2027-01-09")).second.size)
    }

    @Test fun `owned books stay quiet`() = assertEquals(emptyList<String>(), news(shelf(), book(100, owned = true)))

    @Test fun `prices are kept only when they change`() {
        val shelf = shelf().next(book(1500), day.plusDays(1)).first.next(book(1200), day.plusDays(2)).first
        assertEquals(listOf(PricePoint("2026-12-26", 1500), PricePoint("2026-12-28", 1200)), shelf.prices["a"])
    }

    @Test fun `news goes away after two weeks`() {
        val shelf = shelf().next(book(500)).first
        assertEquals(1, shelf.next(book(500), day.plusDays(13)).first.news.size)
        assertEquals(0, shelf.next(book(500), day.plusDays(14)).first.news.size)
    }
}
