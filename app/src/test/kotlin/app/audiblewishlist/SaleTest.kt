package app.audiblewishlist

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class SaleTest {
    private val today = LocalDate.parse("2026-12-26")
    private fun sale(price: Int?, list: Int?, vararg seen: Pair<String, Int>, owned: Boolean = false) =
        Shelf(prices = mapOf("a" to seen.map { PricePoint(it.first, it.second) })).onSale(Book("a", "A", price = price, listPrice = list, owned = owned), today)

    @Test fun `the usual member price is no sale, even at half the list price`() {
        assertFalse(sale(1349, 1575))
        assertFalse(sale(969, 1938))
        assertTrue(sale(968, 1938))
    }

    @Test fun `a recent drop of a tenth is a sale`() {
        assertTrue(sale(900, 1500, "2026-12-01" to 1000, "2026-12-20" to 900))
        assertFalse(sale(901, 1500, "2026-12-01" to 1000, "2026-12-20" to 901))
        assertFalse(sale(1000, 1500, "2026-12-01" to 800, "2026-12-20" to 1000))
    }

    @Test fun `a drop stops counting after 30 days`() {
        assertTrue(sale(900, 1500, "2026-10-01" to 1000, "2026-11-27" to 900))
        assertFalse(sale(900, 1500, "2026-10-01" to 1000, "2026-11-26" to 900))
    }

    @Test fun `only the latest change counts`() = assertFalse(sale(1000, 1500, "2026-12-01" to 1000, "2026-12-10" to 700, "2026-12-20" to 1000))

    @Test fun `owned books and books without a price are never on sale`() {
        assertFalse(sale(200, 2000, owned = true))
        assertFalse(sale(null, 2000))
        assertFalse(sale(200, null))
    }
}
