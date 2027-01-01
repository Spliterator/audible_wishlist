package app.audiblewishlist

import android.media.MediaPlayer
import androidx.compose.ui.test.*
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.util.DataSource

@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class, qualifiers = "w390dp-h844dp-420dpi")
class DiscoverTest : Screens() {
    private val players = mutableListOf<MediaPlayer>()

    @Before fun fillShop() {
        app.sell("B0101", "Departure", "2020-01-05", owned = true, reader = "Old Reader")
        app.sell("B0102", "Second Crossing", "2022-03-04", ratings = 900)
        app.sell("B0103", "Third Crossing", "2024-05-06", ratings = 20)
        app.sell("B0104", "Departure", "2025-06-07", reader = "New Reader", ratings = 5)
        app.sell("B0105", "Future Crossing", "2200-01-01", buyable = false)
        ShadowMediaPlayer.setCreateListener { player, _ -> players += player }
        ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(60_000, 0) }
    }
    private fun discover() {
        open()
        ui.onNodeWithContentDescription("Discover").performClick()
        see("Star Ferry"); tap("Star Ferry")
        see("Third Crossing")
    }
    private fun button(title: String, text: String) = ui.onAllNodes(hasText(text)).let { all ->
        val y = top(title)
        all[all.fetchSemanticsNodes().withIndex().filter { it.value.positionInRoot.y > y }.minBy { it.value.positionInRoot.y }.index]
    }

    @Test fun `Discover hides what I have and what isn't out, and sorts`() {
        discover()
        assertEquals("the owned one is hidden, the new recording isn't", 1, ui.onAllNodesWithText("Departure").fetchSemanticsNodes().size)
        see("You own another recording, read by Old Reader")
        assertFalse(shows("Future Crossing"))
        assertTrue(top("Third Crossing") < top("Second Crossing"))
        shot("discover")
        tap("Popular")
        assertTrue(top("Second Crossing") < top("Third Crossing"))
    }

    @Test fun `a publisher starts at its newest book, and its next page comes at the end`() {
        for (i in 1..60) app.sell(
            "B02%02d".format(i), "Dispatch %02d".format(i), "${LocalDate.parse("2025-01-01").plusDays(i.toLong())}",
            seriesId = null, publisher = "Black Library", owned = i % 2 == 1,
        )
        app.shopDelay = 300
        open()
        runBlocking { app.loadLibrary() }
        ui.onNodeWithContentDescription("Discover").performClick()
        see("Loading")
        see("Dispatch ")
        shot("discover start")
        see("Dispatch 60")
        ui.onNode(hasScrollToIndexAction() and hasAnyDescendant(hasText("Dispatch 60"))).performScrollToIndex(25)
        see("Dispatch 10")
    }

    @Test fun `a book is added from Discover, and undone`() {
        discover()
        button("Third Crossing", "Add to wishlist").performClick()
        see("On wishlist")
        assertTrue("B0103" in app.onList)
        assertEquals("the buttons stay on one line", top("Undo"), button("Third Crossing", "Play sample").fetchSemanticsNode().positionInRoot.y)
        assertTrue(app.shelf.value.books.any { it.asin == "B0103" })
        shot("discover added")
        tap("Undo")
        repeat(300) { ui.waitForIdle(); if (!shows("On wishlist")) return@repeat; Thread.sleep(10); shadowOf(app.mainLooper).idle() }
        assertFalse("B0103" in app.onList)
        assertFalse(app.shelf.value.books.any { it.asin == "B0103" })
    }

    @Test fun `a book that couldn't be added says so`() {
        discover()
        app.addingWorks = false
        button("Third Crossing", "Add to wishlist").performClick()
        see("Audible didn't add the book (500)")
        assertFalse(app.shelf.value.books.any { it.asin == "B0103" })
    }

    @Test fun `a sample plays, and stops when its page closes or another one starts`() {
        discover()
        button("Third Crossing", "Play sample").performClick()
        ui.waitForIdle(); shadowOf(app.mainLooper).idle(); see("Stop sample")
        assertEquals(DataSource.toDataSource("https://samples.example.com/B0103.mp3"), shadowOf(players.single()).dataSource)
        button("Second Crossing", "Play sample").performClick()
        ui.waitForIdle(); shadowOf(app.mainLooper).idle(); see("Stop sample")
        assertEquals(1, ui.onAllNodesWithText("Stop sample").fetchSemanticsNodes().size)
        assertEquals(ShadowMediaPlayer.State.END, shadowOf(players[0]).state)
        assertEquals(ShadowMediaPlayer.State.STARTED, shadowOf(players[1]).state)
        ui.onNodeWithContentDescription("Back").performClick(); ui.waitForIdle()
        assertEquals(ShadowMediaPlayer.State.END, shadowOf(players[1]).state)
    }

    @Test fun `following from Discover shows in the settings, and can be ended there`() {
        discover()
        tap("Follow")
        see("New Star Ferry books go on your wishlist")
        assertEquals(setOf("B0101", "B0102", "B0103", "B0104"), app.shelf.value.follows.single().known)
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithContentDescription("Settings").performClick()
        see("New recordings of books you own only get the notification")
        ui.onNodeWithText("Unfollow").performScrollTo()
        shot("following")
        tap("Unfollow")
        assertEquals(emptyList<Follow>(), app.shelf.value.follows)
    }

    @Test fun `a book's page shows similar books, which open`() {
        app.sell("B0900", "Quiet Harbor", "2021-01-01", seriesId = null)
        app.similar = listOf("B0101", "B0900")
        open()
        tap("Paper Engines")
        see("More like this"); see("Quiet Harbor")
        assertFalse("owned", shows("Departure"))
        tap("Quiet Harbor")
        see("Add to wishlist")
        shot("similar book")
    }

    @Test fun `a new recording shows under Changed, with a way to add it`() {
        open()
        runBlocking { app.follow(Source("S1", "Star Ferry")) }
        app.sell("B0106", "Departure", "${LocalDate.now()}", reader = "Third Reader")
        work()
        tap("Changed 1")
        see("read by Third Reader. You own the one read by Old Reader")
        shot("recording")
        tap("Departure")
        tap("Add to wishlist")
        see("On wishlist")
        assertTrue("B0106" in app.onList)
    }

    @Test fun `repeats and wishlisted books are left out, but not one just added`() {
        val book = Book("1", "One", released = "2024-01-01")
        assertEquals(listOf("1"), wanted(listOf(book, book), emptyList(), emptyList(), emptySet(), LocalDate.parse("2024-01-01")).map { it.asin })
        assertEquals(emptyList<Book>(), wanted(listOf(book), emptyList(), listOf(book), emptySet(), LocalDate.parse("2024-01-01")))
        assertEquals(1, wanted(listOf(book), emptyList(), listOf(book), setOf("1"), LocalDate.parse("2024-01-01")).size)
    }
}
