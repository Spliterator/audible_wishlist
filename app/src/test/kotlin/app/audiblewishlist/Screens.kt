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
import okhttp3.HttpUrl
import okhttp3.Request
import okio.Buffer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.robolectric.Shadows.shadowOf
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
            "/1.0/wishlist" -> if (it.method == "POST") adding(it) else Answer(body = wishlist.toString())
            "/1.0/library" -> Answer(body = buildJsonObject { put("items", JsonArray(bought)) }.toString())
            "/1.0/catalog/products" -> { Thread.sleep(shopDelay); catalogPage(it.url) }
            "/1.0/customer/information" -> bill?.let { sum ->
                Answer(body = """{"customer_details":{"subscription":{"subscription_details":[{"status":"Active","next_bill_amount":{"currency_value":$sum}}]}}}""")
            } ?: Answer(500)
            else -> other(it)
        }
    }
    override val http get() = web.http

    /** Audible's whole shop, by ID, and which series have which books. */
    val catalog = linkedMapOf<String, JsonObject>()
    val series = mutableMapOf<String, List<String>>()
    var bought = emptyList<JsonObject>()
    var similar = emptyList<String>()
    var addingWorks = true
    var shopDelay = 0L
    val onList get() = wishlist["products"]!!.jsonArray.map { it.jsonObject["asin"]!!.jsonPrimitive.content }

    private fun wishlist(products: List<JsonElement>) { wishlist = buildJsonObject { put("products", JsonArray(products)); put("total_results", products.size) } }
    private fun products(name: String, books: Collection<JsonObject>) = buildJsonObject { put(name, JsonArray(books.toList())); put("total_results", books.size) }.toString()
    private fun adding(request: Request): Answer {
        if (!addingWorks) return Answer(500)
        val asin = Json.parseToJsonElement(Buffer().also { request.body!!.writeTo(it) }.readUtf8()).jsonObject["asin"]!!.jsonPrimitive.content
        if (asin !in onList) wishlist(wishlist["products"]!!.jsonArray + catalog.getValue(asin))
        return Answer(201)
    }
    private fun catalogPage(url: HttpUrl): Answer {
        url.queryParameter("asins")?.let { return Answer(body = products("products", it.split(",").mapNotNull(catalog::get))) }
        val all = catalog.values.filter { it["publisher_name"]!!.jsonPrimitive.content == url.queryParameter("publisher") }
            .sortedByDescending { it["release_date"]!!.jsonPrimitive.content }
        val pages = all.chunked(50)  // Like Audible, too high a page repeats the last one.
        val page = pages.getOrNull(url.queryParameter("page")!!.toInt()) ?: pages.lastOrNull().orEmpty()
        return Answer(body = buildJsonObject { put("products", JsonArray(page)); put("total_results", all.size) }.toString())
    }
    private fun other(request: Request): Answer {
        val parts = request.url.pathSegments
        if (request.method == "DELETE" && parts[1] == "wishlist") {
            wishlist(wishlist["products"]!!.jsonArray.filter { it.jsonObject["asin"]!!.jsonPrimitive.content != parts[2] })
            return Answer(204, "")
        }
        if (parts.last() == "sims") return Answer(body = products("similar_products", similar.map(catalog::getValue)))
        val books = series[parts.last()] ?: return Answer(404)
        return Answer(body = buildJsonObject { putJsonObject("product") { putJsonArray("relationships") {
            addJsonObject { put("asin", "B0PARENT"); put("relationship_to_product", "parent") }
            books.forEach { addJsonObject { put("asin", it); put("relationship_to_product", "child"); put("relationship_type", "series") } }
        } } }.toString())
    }

    /** A made-up book in the shop, in the shape Audible sends. */
    fun sell(
        asin: String, title: String, released: String, seriesId: String? = "S1", author: String = "Ada Finch", reader: String = "Lee Moss",
        publisher: String = "Example Audio", owned: Boolean = false, buyable: Boolean = true, ratings: Int = 10,
    ): JsonObject = buildJsonObject {
        put("asin", asin); put("title", title); put("release_date", released); put("publisher_name", publisher); put("is_buyable", buyable)
        putJsonArray("authors") { addJsonObject { put("name", author) } }
        putJsonArray("narrators") { addJsonObject { put("name", reader) } }
        if (seriesId != null) {
            putJsonArray("series") { addJsonObject { put("asin", seriesId); put("title", "Star Ferry"); put("sequence", "1") } }
            put("publication_name", "Star Ferry")
            series[seriesId] = series[seriesId].orEmpty() + asin
        }
        putJsonObject("customer_rights") { put("is_consumable", owned); put("is_consumable_indefinitely", owned) }
        putJsonObject("price") { putJsonObject("lowest_price") { put("base", 17.5) }; putJsonObject("list_price") { put("base", 25.0) } }
        putJsonObject("rating") { putJsonObject("overall_distribution") { put("num_ratings", ratings); put("average_rating", 4.5) } }
        put("sample_url", "https://samples.example.com/$asin.mp3")
        putJsonObject("product_images") { put("500", "https://example.com/covers/${asin.filter(Char::isDigit)}.jpg") }
    }.also { catalog[asin] = it; if (owned) bought = bought + it }
}

/** The real app on Android's simulated screen, and the ways the tests use it. */
abstract class Screens {
    @get:Rule val ui = createEmptyComposeRule()
    protected val app get() = ApplicationProvider.getApplicationContext<TestApp>()
    protected var scenario: ActivityScenario<MainActivity>? = null

    @Before fun prepare() { WorkManagerTestInitHelper.initializeTestWorkManager(app); drawCovers(app) }
    @After fun close() { scenario?.close() }

    protected fun open(signedIn: Boolean = true, intent: Intent = Intent(app, MainActivity::class.java)) {
        if (signedIn) runBlocking { app.audible.finish(Audible.SignIn(), "code") }
        scenario = ActivityScenario.launch(intent)
        if (signedIn) see("All ${app.wishlist["products"]!!.jsonArray.size}")
    }
    protected fun shows(text: String) = ui.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    protected fun see(text: String) {
        repeat(300) { ui.waitForIdle(); if (shows(text)) return; Thread.sleep(10); shadowOf(app.mainLooper).idle() }
        shot("missing " + text.filter(Char::isLetterOrDigit))
        throw AssertionError("never showed: $text")
    }
    protected fun tap(text: String) {
        val node = ui.onNodeWithText(text, substring = true)
        if (ui.onAllNodes(hasText(text, substring = true) and hasAnyAncestor(hasScrollAction())).fetchSemanticsNodes().isNotEmpty()) node.performScrollTo()
        node.performClick()
        ui.waitForIdle()
    }
    protected fun heard(text: String) = ui.onNodeWithContentDescription(text).assertExists()
    protected fun top(text: String) = ui.onNodeWithText(text).fetchSemanticsNode().positionInRoot.y
    protected fun shot(name: String) {
        val folder = System.getProperty("shots") ?: return
        File(folder).mkdirs()
        val picture = ui.onAllNodes(isRoot()).onFirst().captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, true)
        // A book's page is a window of its own, so it's drawn over the list here.
        ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window?.decorView?.draw(android.graphics.Canvas(picture))
        File(folder, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    protected fun change(title: String, vararg changes: Pair<String, JsonElement>) {
        app.wishlist = JsonObject(app.wishlist + ("products" to JsonArray(app.wishlist["products"]!!.jsonArray.map {
            if (it.jsonObject["title"]!!.jsonPrimitive.content == title) JsonObject(it.jsonObject + changes) else it
        })))
    }

    protected fun work() = runBlocking { TestListenableWorkerBuilder<CheckWorker>(app).build().doWork() }
    protected fun notifications() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications
        .map { it.extras.getString(Notification.EXTRA_TITLE) + " / " + it.extras.getCharSequence(Notification.EXTRA_TEXT) }
}
