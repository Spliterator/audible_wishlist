package app.audiblewishlist

import java.io.File
import java.nio.file.Files
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody

fun newFolder(): File = Files.createTempDirectory("wishlist").toFile()

/** The shape and numbers of a real reply (2026-12-26), cut down to the fields the app reads. The books are made up. */
val recorded: JsonObject by lazy {
    Json.parseToJsonElement(object {}.javaClass.getResource("/wishlist.json")!!.readText()).jsonObject
}
val recordedBooks by lazy { recorded["products"]!!.jsonArray.map { readBook(it.jsonObject) } }

class Answer(val code: Int = 200, val body: String = "{}")

/** Answers requests from the test instead of the internet, and remembers them. */
class Web(var answer: (Request) -> Answer) {
    val requests = mutableListOf<Request>()
    val http = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request().also { synchronized(requests) { requests += it } }
        val reply = answer(request)
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(reply.code).message("")
            .body(reply.body.toResponseBody("application/json".toMediaType())).build()
    }.build()

    fun to(path: String) = requests.filter { it.url.encodedPath == path }
}

const val REGISTERED = """{"response":{"success":{"tokens":{"bearer":{"access_token":"Atna|one","refresh_token":"Atnr|kept","expires_in":"3600"}}}}}"""
const val REFRESHED = """{"access_token":"Atna|two","expires_in":3600,"token_type":"bearer"}"""
