package app.audiblewishlist

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Base64
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class AudibleTest {
    private var now = 1_000_000L
    private val folder = newFolder()
    private val web = Web { answer(it) }
    private val audible = Audible(web.http, folder) { now }
    private var total = 120
    private var good = setOf("Atna|one", "Atna|two")
    private var refresh = Answer(body = REFRESHED)

    private fun answer(request: Request) = when (request.url.encodedPath) {
        "/auth/register" -> Answer(body = REGISTERED)
        "/auth/token" -> refresh
        "/auth/deregister" -> Answer()
        "/1.0/wishlist" -> if (request.header("x-amz-access-token") !in good) Answer(401) else {
            val page = request.url.queryParameter("page")!!.toInt()  // Audible counts pages from 0.
            Answer(body = buildJsonObject {
                put("total_results", total)
                putJsonArray("products") { for (i in page * 50 until minOf((page + 1) * 50, 120)) addJsonObject { put("asin", "B$i"); put("title", "Book $i") } }
            }.toString())
        }
        else -> error("unexpected ${request.url}")
    }
    private fun signIn() = runBlocking { audible.finish(Audible.SignIn(), "code") }
    private fun body(request: Request) = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
    private fun fails(what: suspend () -> Unit): IOException = try { runBlocking { what() }; throw AssertionError("should fail") } catch (error: IOException) { error }

    @Test fun `reads every page`() {
        signIn()
        assertEquals((0 until 120).map { "B$it" }, runBlocking { audible.wishlist() }.map { it.asin })
        assertEquals(3, web.to("/1.0/wishlist").size)
    }

    @Test fun `part of a wishlist is an error, not a shorter wishlist`() {
        signIn()
        total = 121
        assertEquals("Audible sent only 120 of 121 books", fails { audible.wishlist() }.message)
    }

    @Test fun `an empty wishlist is fine`() {
        signIn()
        web.answer = { Answer(body = """{"products":[],"total_results":0}""") }
        assertEquals(emptyList<Book>(), runBlocking { audible.wishlist() })
    }

    @Test fun `a credit's price comes from what the active plan bills`() {
        signIn()
        fun credit(vararg plans: Pair<String, Double>) = plans.joinToString { (status, bill) -> """{"status":"$status","next_bill_amount":{"currency_code":"USD","currency_value":$bill}}""" }.let { list ->
            web.answer = { Answer(body = """{"customer_details":{"subscription":{"subscription_details":[$list]}}}""") }
            runBlocking { audible.creditPrice() }
        }
        assertEquals(1495, credit("Active" to 14.95))
        assertEquals(1148, credit("Active" to 22.95))
        assertEquals(1246, credit("Active" to 149.5))
        assertEquals(956, credit("Active" to 229.5))
        assertNull("Plus alone has no credits", credit("Active" to 7.95))
        assertEquals(1495, credit("Cancelled" to 229.5, "Active" to 14.95))
        assertNull(credit())
        web.answer = { Answer(body = """{"customer_details":{}}""") }
        assertNull(runBlocking { audible.creditPrice() })
        web.answer = { Answer(500) }
        fails { audible.creditPrice() }
    }

    @Test fun `gets a new token when the old one runs out, and keeps it`() {
        signIn()
        now += 3_600_000
        runBlocking { audible.wishlist() }
        assertEquals(1, web.to("/auth/token").size)
        assertTrue(body(web.to("/auth/token")[0]).contains("source_token=Atnr%7Ckept"))
        runBlocking { Audible(web.http, folder) { now }.wishlist() }
        assertEquals(1, web.to("/auth/token").size)
    }

    @Test fun `gets a new token when Audible refuses the old one`() {
        signIn()
        good = setOf("Atna|two")
        assertEquals(120, runBlocking { audible.wishlist() }.size)
    }

    @Test fun `asks to sign in again only when Amazon refuses the login`() {
        signIn()
        good = emptySet()
        refresh = Answer(503)
        assertFalse(fails { audible.wishlist() } is SignInNeeded)
        assertTrue(audible.signedIn)
        refresh = Answer(400)
        assertTrue(fails { audible.wishlist() } is SignInNeeded)
        assertFalse(audible.signedIn)
    }

    @Test fun `the sign-in page and the registration belong together`() {
        val attempt = Audible.SignIn()
        runBlocking { audible.finish(attempt, "the-code") }
        val page = attempt.page.toHttpUrl()
        val sent = Json.parseToJsonElement(body(web.to("/auth/register")[0])).jsonObject["auth_data"]!!.jsonObject
        fun sent(name: String) = sent[name]!!.jsonPrimitive.content
        assertEquals("the-code", sent("authorization_code"))
        assertEquals("device:" + sent("client_id"), page.queryParameter("openid.oa2.client_id"))
        val hash = MessageDigest.getInstance("SHA-256").digest(sent("code_verifier").toByteArray())
        assertEquals(Base64.getUrlEncoder().withoutPadding().encodeToString(hash), page.queryParameter("openid.oa2.code_challenge"))
        assertTrue(String(sent("client_id").chunked(2).map { it.toInt(16).toByte() }.toByteArray()).matches(Regex("[A-Za-z0-9]{40}#A2CZJZGLK2JJVM")))
    }

    @Test fun `takes the code only from Amazon's last page`() {
        val attempt = Audible.SignIn()
        val end = "/ap/maplanding?openid.assoc_handle=x&openid.oa2.authorization_code=ANcode"
        assertEquals("ANcode", attempt.codeIn("https://www.amazon.com$end"))
        assertNull(attempt.codeIn("https://www.amazon.com.evil.example$end"))
        assertNull(attempt.codeIn("https://www.amazon.com/ap/mfa?x=1"))
        assertNull(attempt.codeIn("about:blank"))
    }

    @Test fun `signing out leaves other devices alone`() {
        signIn()
        runBlocking { audible.signOut() }
        assertEquals("""{"deregister_all_existing_accounts":false}""", body(web.to("/auth/deregister")[0]))
        assertFalse(Audible(web.http, folder).signedIn)
    }

    @Test fun `an unreadable file is set aside`() {
        File(folder, "s.json").writeText("{oops")
        val saved = Saved(File(folder, "s.json"), Shelf.serializer(), Shelf())
        assertEquals(Shelf(), saved.value)
        assertEquals("{oops", File(folder, "s.json.broken").readText())
    }
}
