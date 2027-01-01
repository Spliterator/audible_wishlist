package app.audiblewishlist

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

@Serializable
data class Login(val refreshToken: String? = null, val accessToken: String? = null, val expiresAt: Long = 0)

class SignInNeeded : IOException("Audible needs you to sign in again")

// The sign-in follows github.com/mkb79/Audible. Amazon only knows Audible's own apps, so this app signs in as one.
private const val DEVICE_TYPE = "A2CZJZGLK2JJVM"
private const val APP_VERSION = "4.60"
private const val MARKETPLACE = "AF2M0KC94RCEA"  // audible.com
private const val PAGE = 50
private const val PARTS = "contributors,customer_rights,goodreads_ratings,media,price,product_attrs,product_desc,product_extended_attrs,rating,sample,series"

/** What each plan bills, and how many credits that buys (audible.com, 2026). Audible's reply doesn't count the credits. */
private val PLANS = mapOf(1495 to 1, 2295 to 2, 14950 to 12, 22950 to 24)

/** How Discover sorts. `code` is Audible's name for it. */
enum class Order(val label: String, val code: String) { Newest("Newest", "-ReleaseDate"), Popular("Popular", "BestSellers"), Top("Top rated", "AvgRating") }

/** The part of Audible this app uses. The only things it ever changes are wishlist entries: `add` and `remove`. */
class Audible(private val http: OkHttpClient, folder: File, private val clock: () -> Long = System::currentTimeMillis) {
    private val login = Saved(File(folder, "login.json"), Login.serializer(), Login())
    private val refreshing = Mutex()
    val signedIn: Boolean get() = login.value.refreshToken != null

    /** One try at signing in. */
    class SignIn {
        private val random = SecureRandom()
        internal val serial = String(CharArray(40) { LETTERS[random.nextInt(LETTERS.length)] })
        internal val verifier = encode(ByteArray(32).also(random::nextBytes))
        internal val clientId = "$serial#$DEVICE_TYPE".toByteArray().joinToString("") { "%02x".format(it) }

        val page: String = "https://www.amazon.com/ap/signin".toHttpUrl().newBuilder()
            .addQueryParameter("openid.oa2.response_type", "code")
            .addQueryParameter("openid.oa2.code_challenge_method", "S256")
            .addQueryParameter("openid.oa2.code_challenge", encode(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray())))
            .addQueryParameter("openid.return_to", "https://www.amazon.com/ap/maplanding")
            .addQueryParameter("openid.assoc_handle", "amzn_audible_ios_us")
            .addQueryParameter("openid.identity", "http://specs.openid.net/auth/2.0/identifier_select")
            .addQueryParameter("pageId", "amzn_audible_ios")
            .addQueryParameter("accountStatusPolicy", "P1")
            .addQueryParameter("openid.claimed_id", "http://specs.openid.net/auth/2.0/identifier_select")
            .addQueryParameter("openid.mode", "checkid_setup")
            .addQueryParameter("openid.ns.oa2", "http://www.amazon.com/ap/ext/oauth/2")
            .addQueryParameter("openid.oa2.client_id", "device:$clientId")
            .addQueryParameter("openid.ns.pape", "http://specs.openid.net/extensions/pape/1.0")
            .addQueryParameter("marketPlaceId", MARKETPLACE)
            .addQueryParameter("openid.oa2.scope", "device_auth_access")
            .addQueryParameter("forceMobileLayout", "true")
            .addQueryParameter("openid.ns", "http://specs.openid.net/auth/2.0")
            .addQueryParameter("openid.pape.max_auth_age", "0")
            .build().toString()

        /** The code in the address Amazon ends on, or null while the sign-in is still going. */
        fun codeIn(address: String): String? {
            val url = try { address.toHttpUrl() } catch (error: IllegalArgumentException) { return null }
            if (url.host != "www.amazon.com" || url.encodedPath != "/ap/maplanding") return null
            return url.queryParameter("openid.oa2.authorization_code")
        }

        private companion object {
            val LETTERS = (('a'..'z') + ('A'..'Z') + ('0'..'9')).joinToString("")
            fun encode(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }
    }

    suspend fun finish(signIn: SignIn, code: String) {
        val body = buildJsonObject {
            putJsonArray("requested_token_type") { add("bearer"); add("mac_dms"); add("website_cookies"); add("store_authentication_cookie") }
            putJsonObject("cookies") { putJsonArray("website_cookies") { }; put("domain", ".amazon.com") }
            putJsonObject("registration_data") {
                put("domain", "Device")
                put("app_version", APP_VERSION)
                put("device_serial", signIn.serial)
                put("device_type", DEVICE_TYPE)
                put("device_name", "%FIRST_NAME%%FIRST_NAME_POSSESSIVE_STRING%%DUPE_STRATEGY_1ST%Audible for iPhone")
                put("os_version", "26.2")
                put("software_version", "46000856")
                put("device_model", "iPhone")
                put("app_name", "Audible")
            }
            putJsonObject("auth_data") {
                put("client_id", signIn.clientId)
                put("authorization_code", code)
                put("code_verifier", signIn.verifier)
                put("code_algorithm", "SHA-256")
                put("client_domain", "DeviceLegacy")
            }
            putJsonArray("requested_extensions") { add("device_info"); add("customer_info") }
        }
        val reply = send(Request.Builder().url("https://api.amazon.com/auth/register").post(body.toString().toRequestBody(JSON)).build())
        if (reply.code != 200) throw IOException("Amazon refused the sign-in (${reply.code})")
        val bearer = reply.json()["response"].at("success").at("tokens").at("bearer")
        val refresh = bearer.at("refresh_token").string() ?: throw IOException("Amazon's sign-in reply had no login in it")
        login.update { Login(refresh, bearer.at("access_token").string(), expiry(bearer.at("expires_in").string())) }
    }

    /** Forgets the sign-in and takes this app off the Amazon account. Only this app: other devices stay. */
    suspend fun signOut() {
        val request = Request.Builder().url("https://api.amazon.com/auth/deregister")
            .post("""{"deregister_all_existing_accounts":false}""".toRequestBody(JSON))
        val reply = authorized(request)
        if (reply.code != 200) throw IOException("Amazon refused to sign out (${reply.code})")
        login.update { Login() }
    }

    /** The whole wishlist, or an exception. Never part of it: missing books would look like removed ones. */
    suspend fun wishlist(): List<Book> {
        val books = LinkedHashMap<String, Book>()
        var total = 0
        for (page in 0..100) {
            val url = "https://api.audible.com/1.0/wishlist".toHttpUrl().newBuilder()
                .addQueryParameter("num_results", "$PAGE").addQueryParameter("page", "$page")
                .addQueryParameter("sort_by", "-DateAdded").addQueryParameter("image_sizes", "500")
                .addQueryParameter("response_groups", PARTS).build()
            val reply = authorized(Request.Builder().url(url))
            if (reply.code != 200) throw IOException("Audible answered with an error (${reply.code})")
            val json = reply.json()
            total = json["total_results"].string()?.toIntOrNull() ?: throw IOException("Audible's reply had no wishlist in it")
            val found = (json["products"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().map(::readBook)
            found.associateByTo(books) { it.asin }
            if (books.size >= total || found.isEmpty()) break
        }
        if (books.size < total) throw IOException("Audible sent only ${books.size} of $total books")
        return books.values.toList()
    }

    /** What one credit costs on this account's plan, in cents. Null without a plan whose credits are known, such as during an offer. */
    suspend fun creditPrice(): Int? {
        val url = "https://api.audible.com/1.0/customer/information?response_groups=subscription_details_premium"
        val reply = authorized(Request.Builder().url(url))
        if (reply.code != 200) throw IOException("Audible answered with an error (${reply.code})")
        val plans = reply.json()["customer_details"].at("subscription").at("subscription_details") as? JsonArray
        return plans.orEmpty().filter { it.at("status").string() == "Active" }.firstNotNullOfOrNull { plan ->
            val bill = plan.at("next_bill_amount").at("currency_value").string()?.toDoubleOrNull()?.let { (it * 100).roundToInt() }
            PLANS[bill]?.let { credits -> (bill!!.toDouble() / credits).roundToInt() }
        }
    }

    /** Every book in the library, without the descriptions. That includes Plus books that aren't owned. */
    suspend fun library(): List<Book> {
        val books = mutableListOf<Book>()
        for (page in 1..20) {  // Unlike the wishlist, pages count from 1.
            val json = get("library", "num_results" to "$LIBRARY_PAGE", "page" to "$page", "response_groups" to "contributors,customer_rights,product_attrs,product_desc,series")
            val found = (json["items"] as? JsonArray ?: throw IOException("Audible's reply had no library in it")).filterIsInstance<JsonObject>()
            found.mapTo(books) { readBook(it).copy(summary = null) }
            if (found.size < LIBRARY_PAGE) break
        }
        return books
    }

    /** The IDs of all books in a series, placeholders for future ones included. */
    suspend fun series(id: String): List<String> {
        val parts = get("catalog/products/$id", "response_groups" to "relationships")["product"].at("relationships") as? JsonArray
            ?: throw IOException("Audible didn't say which books are in this series")
        return parts.filter { it.at("relationship_to_product").string() == "child" }.mapNotNull { it.at("asin").string() }.distinct()
    }

    suspend fun books(asins: List<String>): List<Book> = asins.chunked(PAGE).flatMap { some ->
        get("catalog/products", "asins" to some.joinToString(","), "num_results" to "$PAGE", *DETAILS).books("products")
    }

    /** One page of a publisher's books, and whether there are more. Pages count from 0, and too high a page repeats the last one. */
    suspend fun published(publisher: String, order: Order, page: Int): Pair<List<Book>, Boolean> {
        val json = get("catalog/products", "publisher" to publisher, "products_sort_by" to order.code, "num_results" to "$PAGE", "page" to "$page", *DETAILS)
        return json.books("products") to ((page + 1) * PAGE < (json["total_results"].string()?.toIntOrNull() ?: 0))
    }

    suspend fun similar(asin: String): List<Book> =
        get("catalog/products/$asin/sims", "similarity_type" to "RawSimilarities", "num_results" to "20", *DETAILS).books("similar_products")

    /** Adding a book that's already there changes nothing. */
    suspend fun add(asin: String) {
        val body = buildJsonObject { put("asin", asin) }.toString().toRequestBody(JSON)
        val reply = authorized(Request.Builder().url("https://api.audible.com/1.0/wishlist").post(body))
        if (reply.code !in 200..299) throw IOException("Audible didn't add the book (${reply.code})")
    }

    suspend fun remove(asin: String) {
        val reply = authorized(Request.Builder().url("https://api.audible.com/1.0/wishlist/$asin").delete())
        if (reply.code !in 200..299) throw IOException("Audible didn't remove the book (${reply.code})")
    }

    private suspend fun get(path: String, vararg query: Pair<String, String>): JsonObject {
        val url = "https://api.audible.com/1.0/$path".toHttpUrl().newBuilder()
        query.forEach { (name, value) -> url.addQueryParameter(name, value) }
        val reply = authorized(Request.Builder().url(url.build()))
        if (reply.code != 200) throw IOException("Audible answered with an error (${reply.code})")
        return reply.json()
    }

    private suspend fun authorized(request: Request.Builder): Reply {
        val token = token(null)
        val reply = send(request.header("x-amz-access-token", token).build())
        return if (reply.code != 401) reply else send(request.header("x-amz-access-token", token(token)).build())
    }

    /** A working access token. `refused` is one Audible just turned down. */
    private suspend fun token(refused: String?): String = refreshing.withLock {
        val now = login.value
        val refresh = now.refreshToken ?: throw SignInNeeded()
        now.accessToken?.takeIf { it != refused && clock() < now.expiresAt }?.let { return it }
        val form = FormBody.Builder().add("app_name", "Audible").add("app_version", APP_VERSION).add("source_token", refresh)
            .add("requested_token_type", "access_token").add("source_token_type", "refresh_token").build()
        val reply = send(Request.Builder().url("https://api.amazon.com/auth/token").post(form).build())
        if (reply.code == 400 || reply.code == 401) {
            login.update { Login() }
            throw SignInNeeded()
        }
        if (reply.code != 200) throw IOException("Amazon answered with an error (${reply.code})")
        val json = reply.json()
        val token = json["access_token"].string() ?: throw IOException("Amazon's reply had no token in it")
        login.update { it.copy(accessToken = token, expiresAt = expiry(json["expires_in"].string())) }
        token
    }

    /** A minute early, so a token can't run out on the way. */
    private fun expiry(seconds: String?) = clock() + ((seconds?.toLongOrNull() ?: 0) - 60) * 1000

    private class Reply(val code: Int, val body: String) {
        fun json(): JsonObject = try {
            lenient.parseToJsonElement(body) as? JsonObject
        } catch (error: kotlinx.serialization.SerializationException) {
            null
        } ?: throw IOException("The reply couldn't be read")
    }

    private suspend fun send(request: Request) = withContext(Dispatchers.IO) {
        http.newCall(request).execute().use { Reply(it.code, it.body.string()) }
    }

    private companion object {
        const val LIBRARY_PAGE = 1000
        val DETAILS = arrayOf("image_sizes" to "500", "response_groups" to PARTS)
        val JSON = "application/json".toMediaType()
        // Delisted books can come without a title.
        fun JsonObject.books(name: String) = (get(name) as? JsonArray).orEmpty().filterIsInstance<JsonObject>().filter { it["title"].string() != null }.map(::readBook)
        fun JsonElement?.at(name: String): JsonElement? = (this as? JsonObject)?.get(name)
        fun JsonElement?.string(): String? = (this as? JsonPrimitive)?.contentOrNull
    }
}
