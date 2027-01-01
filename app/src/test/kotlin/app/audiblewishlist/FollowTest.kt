package app.audiblewishlist

import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Following a series, through the real app and its background check. Dates are relative, since the app reads the real clock. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class)
class FollowTest : Screens() {
    private val ferry = Source("S1", "Star Ferry")
    private fun day(days: Long) = "${LocalDate.now().plusDays(days)}"
    private val followed get() = app.shelf.value.follows.single()

    @Before fun signIn() = runBlocking {
        app.sell("B0101", "Departure", day(-900), owned = true, reader = "Old Reader")
        app.sell("B0102", "Second Crossing", day(-400))
        app.audible.finish(Audible.SignIn(), "code")
    }
    private fun follow(source: Source = ferry) = runBlocking { app.follow(source) }
    private fun added() = app.onList.filter { it in app.catalog }

    @Test fun `a new book is added once, with a notification, and shows under Changed`() {
        follow()
        work()
        assertEquals("the back catalog stays out", emptyList<String>(), added())
        app.sell("B0103", "Third Crossing", day(0))
        work(); work()
        assertEquals(listOf("B0103"), added())
        assertEquals(listOf("Third Crossing / New in Star Ferry, added to your wishlist"), notifications())
        assertEquals(1, app.web.requests.count { it.method == "POST" && it.url.encodedPath == "/1.0/wishlist" })
        assertTrue(app.shelf.value.books.any { it.asin == "B0103" })
        assertEquals("B0103", app.shelf.value.news.single().asin)
    }

    @Test fun `a book taken off the wishlist stays off`() {
        follow()
        app.sell("B0103", "Third Crossing", day(0))
        work()
        runBlocking { app.remove("B0103") }
        work()
        assertEquals(emptyList<String>(), added())
        assertEquals(1, notifications().size)
    }

    @Test fun `placeholders and pre-orders wait until they are out`() {
        app.sell("B0103", "Third Crossing", "2200-01-01", buyable = false)
        app.sell("B0104", "Fourth Crossing", day(5))
        follow()
        work()
        assertEquals(emptyList<String>(), added())
        app.sell("B0103", "Third Crossing", day(0))
        app.sell("B0104", "Fourth Crossing", day(0))
        work()
        assertEquals(listOf("B0103", "B0104"), added().sorted())
    }

    @Test fun `an old book that Audible files under the series later isn't new`() {
        follow()
        app.sell("B0103", "Short Story", day(-31))
        app.sell("B0104", "Listed Late", day(-30))
        work()
        assertEquals(listOf("B0104"), added())
        assertTrue("B0103" in followed.known)
    }

    @Test fun `a new recording of an owned book is told with both narrators, and not added`() {
        follow()
        app.sell("B0103", "departure", day(0), reader = "New Reader")
        work(); work()
        assertEquals(emptyList<String>(), added())
        assertEquals(listOf("departure / New recording, read by New Reader. You own the one read by Old Reader"), notifications())
        assertEquals(listOf("B0103"), app.shelf.value.recordings.map { it.asin })
    }

    @Test fun `a re-release with the same narrator says so`() {
        follow()
        app.sell("B0103", "Departure", day(0), reader = "Old Reader")
        work()
        assertEquals(emptyList<String>(), added())
        assertEquals(listOf("Departure / Re-release of a book you own, with the same narrator (Old Reader)"), notifications())
    }

    @Test fun `the same title by someone else is a different book`() {
        follow()
        app.sell("B0103", "Departure", day(0), author = "Someone Else")
        work()
        assertEquals(listOf("B0103"), added())
    }

    @Test fun `a book bought right away is neither added nor told`() {
        follow()
        app.sell("B0103", "Third Crossing", day(0), owned = true)
        work()
        assertEquals(emptyList<String>(), added()); assertEquals(emptyList<String>(), notifications())
    }

    @Test fun `a book Audible wouldn't add is tried again`() {
        follow()
        app.sell("B0103", "Third Crossing", day(0))
        app.addingWorks = false
        work()
        assertTrue(followed.failed); assertEquals(emptyList<String>(), notifications())
        app.addingWorks = true
        work()
        assertFalse(followed.failed); assertEquals(listOf("B0103"), added()); assertEquals(1, notifications().size)
    }

    @Test fun `a series that can't be read doesn't stop the others`() {
        app.sell("B0201", "Elsewhere", day(-900), seriesId = "S0")
        follow(Source("S0", "Other")); follow()
        app.series.remove("S0")
        app.sell("B0103", "Third Crossing", day(0))
        work()
        assertEquals(listOf("B0103"), added())
        assertEquals(mapOf("S0" to true, "S1" to false), app.shelf.value.follows.associate { it.source.id to it.failed })
    }

    @Test fun `all of a publisher counts as one franchise, and a book in two followed sources is added once`() {
        app.sell("B0301", "Iron Dawn", day(-50), publisher = "Black Library")
        follow(Source("publisher:Black Library", "Warhammer")); follow()
        app.sell("B0302", "Iron Dusk", day(-1), publisher = "Black Library")
        work(); work()
        assertEquals(listOf("B0302"), added())
        assertEquals(listOf("Iron Dusk / New in Warhammer, added to your wishlist"), notifications())
    }

    @Test fun `series come from the books, most books first, with the franchise beside them`() {
        fun book(asin: String, series: String, publisher: String? = null) = Book(asin, asin, series = series, seriesId = "id $series", publisher = publisher)
        val found = sources(listOf(book("1", "Solo"), book("2", "Heresy", "Black Library"), book("3", "Heresy", "Black Library"), book("4", "Ghosts", "Black Library"), Book("5", "Alone")))
        assertEquals(listOf("Warhammer", "Heresy", "Ghosts", "Solo"), found.map { it.name })
    }
}
