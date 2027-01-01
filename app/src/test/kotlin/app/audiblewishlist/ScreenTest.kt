package app.audiblewishlist

import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.work.*
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

class TestApp : App() {
    var wishlist = recorded
    var offline = false
    var bill: Double? = 14.95
    val web = Web {
        if (offline) throw IOException("offline")
        when (it.url.encodedPath) {
            "/auth/register" -> Answer(body = REGISTERED)
            "/auth/token" -> Answer(400)
            "/1.0/wishlist" -> Answer(body = wishlist.toString())
            "/1.0/customer/information" -> bill?.let { sum ->
                Answer(body = """{"customer_details":{"subscription":{"subscription_details":[{"status":"Active","next_bill_amount":{"currency_value":$sum}}]}}}""")
            } ?: Answer(500)
            else -> Answer(404)
        }
    }
    override val http get() = web.http
}

/** The real app on Android's simulated screen, with Audible's recorded reply. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class, qualifiers = "w390dp-h844dp-420dpi")
class ScreenTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before fun prepare() { WorkManagerTestInitHelper.initializeTestWorkManager(app); drawCovers(app) }
    @After fun close() { scenario?.close() }

    private fun open(signedIn: Boolean = true, intent: Intent = Intent(app, MainActivity::class.java)) {
        if (signedIn) runBlocking { app.audible.finish(Audible.SignIn(), "code") }
        scenario = ActivityScenario.launch(intent)
        if (signedIn) see("All ${app.wishlist["products"]!!.jsonArray.size}")
    }
    private fun shows(text: String) = ui.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun see(text: String) {
        repeat(300) { ui.waitForIdle(); if (shows(text)) return; Thread.sleep(10); shadowOf(app.mainLooper).idle() }
        shot("missing " + text.filter(Char::isLetterOrDigit))
        throw AssertionError("never showed: $text")
    }
    private fun tap(text: String) {
        val node = ui.onNodeWithText(text, substring = true)
        if (ui.onAllNodes(hasText(text, substring = true) and hasAnyAncestor(hasScrollAction())).fetchSemanticsNodes().isNotEmpty()) node.performScrollTo()
        node.performClick()
        ui.waitForIdle()
    }
    private fun heard(text: String) = ui.onNodeWithContentDescription(text).assertExists()
    private fun top(text: String) = ui.onNodeWithText(text).fetchSemanticsNode().positionInRoot.y
    private fun shot(name: String) {
        val folder = System.getProperty("shots") ?: return
        File(folder).mkdirs()
        val picture = ui.onAllNodes(isRoot()).onFirst().captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, true)
        // A book's page is a window of its own, so it's drawn over the list here.
        ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window?.decorView?.draw(android.graphics.Canvas(picture))
        File(folder, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun change(title: String, vararg changes: Pair<String, JsonElement>) {
        app.wishlist = JsonObject(app.wishlist + ("products" to JsonArray(app.wishlist["products"]!!.jsonArray.map {
            if (it.jsonObject["title"]!!.jsonPrimitive.content == title) JsonObject(it.jsonObject + changes) else it
        })))
    }

    @Test fun `shows the wishlist with prices, ratings and Plus`() {
        open()
        see("$13.49"); see("Read by Nora Vance"); heard("Audible 4.5 out of 5, 1,267 ratings"); heard("Goodreads 3.9 out of 5, 19,346 ratings")
        assertFalse(shows("Audible 4.5"))
        shot("list")
        tap("In Plus 2")
        see("In Plus until Dec 31")
        assertFalse(shows("Paper Engines"))
        shot("plus")
    }

    @Test fun `Under a credit follows the plan, and my own price replaces it`() {
        open()
        tap("Under a credit 4")
        see("at $14.95 a credit"); see("Paper Engines")
        assertFalse(shows("The Curious Mind"))  // $14.98
        shot("credit")
        ui.onNodeWithContentDescription("Settings").performClick()
        see("A credit costs $14.95 on your Audible plan")
        ui.onNodeWithContentDescription("Use my own credit price").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Use my own credit price, amount").performTextReplacement("12.50")
        shot("settings credit")
        ui.onNodeWithContentDescription("Back").performClick()
        see("Under a credit 1"); see("Lost Banners")
        assertFalse(shows("Paper Engines"))
        app.shelf.update { it.copy(ownCredit = null) }
        see("Under a credit 4")
    }

    @Test fun `without an answer about the plan, the wishlist still loads and the last credit price stays`() {
        app.bill = null
        open()
        see("Under a credit 4")
        assertNull(app.shelf.value.planCredit)
        app.bill = 149.5
        runBlocking { app.check() }
        assertEquals(1246, app.shelf.value.planCredit)
        app.bill = null
        runBlocking { app.check() }
        assertEquals(1246, app.shelf.value.planCredit)
    }

    @Test fun `Sale shows only what is cheaper than the usual member price`() {
        change("Deep Stair", "price" to buildJsonObject {
            putJsonObject("lowest_price") { put("base", 4.989999771118164) }
            putJsonObject("list_price") { put("base", 23.450000762939453) }
        })
        open()
        tap("Sale 1")
        see("Deep Stair"); see("Sale, 78% off list price"); see("The usual member discount")
        assertFalse(shows("Paper Engines"))
        shot("sale")
    }

    @Test fun `Sale says when there is none`() {
        open()
        tap("Sale 0")
        see("Nothing on your wishlist is on sale")
    }

    @Test fun `sorts, turns around and groups`() {
        open()
        tap("Price")
        see("Price, lowest")
        tap("Franchise")
        see("Franchise, most first"); see("Warhammer")
        assertTrue(top("Warhammer") < top("Lost Banners"))
        shot("franchise")
        tap("Franchise")
        see("Franchise, A to Z")
    }

    @Test fun `searches`() {
        open()
        ui.onNodeWithContentDescription("Search").performTextInput("vance")
        see("Paper Engines")
        assertFalse(shows("Deep Stair"))
        ui.onNodeWithContentDescription("Search").performTextReplacement("zzz")
        see("No wishlist book matches")
    }

    @Test fun `a book opens, takes a limit, and links to Audible`() {
        open()
        tap("Paper Engines")
        see("Lowest seen")
        ui.onNodeWithContentDescription("Price limit, amount").performScrollTo().performTextInput("9.50")
        tap("Set limit")
        shot("book")
        assertEquals(mapOf("B000000001" to 950), app.shelf.value.targets)
        tap("Open in Audible")
        scenario!!.onActivity {
            val intent = generateSequence { shadowOf(it).nextStartedActivity }.first { next -> next.action == Intent.ACTION_VIEW }
            assertEquals("https://www.audible.com/pd/B000000001", intent.dataString)
        }
    }

    @Test fun `a description shows without HTML`() {
        open()
        tap("Paper Engines")
        see("A made-up story about salt & glass.")
        assertFalse(shows("<p>") || shows("</p>"))
    }

    @Test fun `ratings can be numbers instead of stars`() {
        open()
        ui.onNodeWithContentDescription("Settings").performClick()
        ui.onNodeWithContentDescription("Show as stars").performClick()
        ui.onNodeWithContentDescription("Back").performClick()
        see("Audible 4.5 (1,267)"); see("Goodreads 3.9 (19,346)")
        ui.onNodeWithContentDescription("Audible 4.5 out of 5, 1,267 ratings").assertDoesNotExist()
        shot("numbers")
        assertFalse(app.shelf.value.stars)
    }

    @Test fun `alert settings are kept`() {
        open()
        ui.onNodeWithContentDescription("Settings").performClick()
        see("Checked twice a day")
        shot("settings")
        ui.onNodeWithContentDescription("Price falls to this or less, amount").performTextReplacement("6")
        ui.onNodeWithContentDescription("A book joins Plus").performClick()
        ui.onNodeWithContentDescription("Price drops by at least").performClick()
        ui.waitForIdle()
        assertEquals(Rules(priceAtMost = 600, dropPercent = null, joinsPlus = false), app.shelf.value.rules)
    }

    @Test fun `first run asks to sign in`() {
        open(signedIn = false)
        see("Sign in to Audible")
        shot("welcome")
    }

    @Test fun `a failed check keeps the list and says so`() {
        open()
        app.offline = true
        tap("Check now")
        see("offline")
        see("Paper Engines")
    }

    private fun work() = runBlocking { TestListenableWorkerBuilder<CheckWorker>(app).build().doWork() }
    private fun notifications() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications
        .map { it.extras.getString(Notification.EXTRA_TITLE) + " / " + it.extras.getCharSequence(Notification.EXTRA_TEXT) }

    @Test fun `the background check notifies about a sale, and the tap shows it`() {
        // One book is about to leave Plus: the second change. Dated from today, since the app reads the real clock.
        change("The Curious Mind", "customer_rights" to buildJsonObject {
            put("is_consumable", true); put("is_consumable_indefinitely", false)
            put("is_consumable_until", "${java.time.LocalDate.now().plusDays(5)}T12:00:00Z")
        })
        runBlocking { app.audible.finish(Audible.SignIn(), "code"); app.check() }
        change("Deep Stair", "price" to buildJsonObject { putJsonObject("lowest_price") { put("base", 4.989999771118164) } })
        assertEquals(ListenableWorker.Result.success(), work())
        assertEquals(listOf("Deep Stair / $4.99, was $15.99, now less than a credit"), notifications())
        assertEquals(ListenableWorker.Result.success(), work())
        assertEquals(1, notifications().size)
        open(intent = Intent(app, MainActivity::class.java).putExtra(SHOW_NEWS, true))
        see("$4.99, was $15.99")
        assertFalse(shows("Paper Engines"))
        see("Changed 2"); see("Price drops, Plus changes")
        shot("changed")
    }

    @Test fun `the background check tries again when offline`() {
        runBlocking { app.audible.finish(Audible.SignIn(), "code") }
        app.offline = true
        assertEquals(ListenableWorker.Result.retry(), work())
        assertEquals(emptyList<String>(), notifications())
    }

    @Test fun `the background check says when signing in is needed`() {
        assertEquals(ListenableWorker.Result.success(), work())
        assertEquals(listOf("Sign in to Audible again / Wishlist alerts are paused until you do."), notifications())
    }
}
