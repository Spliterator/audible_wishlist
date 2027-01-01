package app.audiblewishlist

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

/** One book, on the wishlist or not. Prices are in cents. */
@Serializable
data class Book(
    val asin: String,
    val title: String,
    val subtitle: String? = null,
    val authors: List<String> = emptyList(),
    val narrators: List<String> = emptyList(),
    val series: String? = null,
    val seriesId: String? = null,
    val number: String? = null,
    /** What the Franchise sort groups by. Wider than the series: all of Black Library is "Warhammer". */
    val franchise: String? = null,
    val publisher: String? = null,
    val cover: String? = null,
    /** The address of a sample, an MP3 of a few minutes. */
    val sample: String? = null,
    val minutes: Int? = null,
    val released: String? = null,
    val added: String = "",
    val summary: String? = null,
    val price: Int? = null,
    val listPrice: Int? = null,
    val rating: Double? = null,
    val ratings: Int = 0,
    val goodreads: Double? = null,
    val goodreadsRatings: Int = 0,
    val buyable: Boolean = true,
    val owned: Boolean = false,
    val plus: Boolean = false,
    /** The last day in Plus (yyyy-mm-dd), or null while Audible hasn't set one. */
    val plusUntil: String? = null,
)

/** Publishers whose many series belong to one franchise. */
val FRANCHISES = mapOf("Black Library" to "Warhammer", "The Great Courses" to "The Great Courses")
private val NUMBER = Regex("""\d+(\.\d+)?(-\d+(\.\d+)?)?""")

fun readBook(json: JsonObject): Book {
    val series = json.list("series")
    val name = json.text("publication_name") ?: series.firstOrNull()?.text("title")
    val price = json.child("price")
    val rating = json.child("rating")?.child("overall_distribution")
    val ratings = rating?.number("num_ratings")?.toInt() ?: 0
    val goodreads = json.child("goodreads_ratings")
    val rights = json.child("customer_rights")
    val owned = rights?.flag("is_consumable_indefinitely") == true
    val plus = !owned && rights?.flag("is_consumable") == true
    return Book(
        asin = json.text("asin") ?: throw SerializationProblem("a book without an ID"),
        title = json.text("title") ?: "Untitled",
        subtitle = json.text("subtitle"),
        authors = json.list("authors").mapNotNull { it.text("name") },
        narrators = json.list("narrators").mapNotNull { it.text("name") },
        series = name?.removePrefix("Archived: "),
        seriesId = series.firstOrNull { it.text("title") == name }?.text("asin"),
        number = series.firstOrNull { it.text("title") == name }?.text("sequence")?.takeIf(NUMBER::matches),
        franchise = FRANCHISES[json.text("publisher_name")] ?: name,
        publisher = json.text("publisher_name"),
        sample = json.text("sample_url"),
        cover = json.child("product_images")?.text("500"),
        minutes = json.number("runtime_length_min")?.toInt(),
        released = json.text("release_date"),
        added = json.text("added_timestamp").orEmpty(),
        summary = json.text("merchandising_summary"),
        price = price?.child("lowest_price")?.cents(),
        listPrice = price?.child("list_price")?.cents(),
        rating = rating?.number("average_rating")?.takeIf { ratings > 0 },
        ratings = ratings,
        goodreads = goodreads?.number("rating_num")?.takeIf { it > 0 },
        goodreadsRatings = goodreads?.text("count")?.filter(Char::isDigit)?.toIntOrNull() ?: 0,
        buyable = json.flag("is_buyable") != false,
        owned = owned,
        plus = plus,
        plusUntil = rights?.text("is_consumable_until")?.takeIf { plus }?.let { Instant.parse(it).atZone(ZoneOffset.UTC).toLocalDate() }
            ?.takeIf { it.year < 2090 }?.toString(),  // Audible writes "no end" as 2099.
    )
}

class SerializationProblem(what: String) : java.io.IOException("Audible sent $what")

private fun JsonObject.child(name: String) = get(name) as? JsonObject
private fun JsonObject.list(name: String) = (get(name) as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
private fun JsonObject.text(name: String) = (get(name) as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)
private fun JsonObject.number(name: String) = (get(name) as? JsonPrimitive)?.doubleOrNull
private fun JsonObject.flag(name: String) = (get(name) as? JsonPrimitive)?.booleanOrNull
private fun JsonObject.cents() = number("base")?.let { (it * 100).roundToInt() }

private val BREAK = Regex("""\s*(<br\s*/?>|</(p|div|li)>)\s*""", RegexOption.IGNORE_CASE)
private val TAG = Regex("""</?[a-z][^>]*(>|$)""", RegexOption.IGNORE_CASE)
private val CODE = Regex("""&(#\d{1,7}|#[xX][0-9a-fA-F]{1,6}|[a-z]+);""")
private val CODES = mapOf(
    "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ", "ndash" to "–", "mdash" to "—",
    "hellip" to "…", "lsquo" to "‘", "rsquo" to "’", "ldquo" to "“", "rdquo" to "”",
)

/** Audible's descriptions are HTML. This keeps the words and the line breaks. */
fun plainText(html: String): String = html.replace(BREAK, "\n").replace(TAG, "").replace(CODE) { match ->
    val code = match.groupValues[1]
    val number = if (code.startsWith("#x", true)) code.drop(2).toInt(16) else if (code.startsWith("#")) code.drop(1).toInt() else null
    if (number == null) CODES[code] ?: match.value
    else if (Character.isValidCodePoint(number)) String(Character.toChars(number)) else ""
}.trim()

fun money(cents: Int) = "$%,d.%02d".format(cents / 100, cents % 100)
fun shortDate(date: LocalDate): String = date.format(java.time.format.DateTimeFormatter.ofPattern("MMM d", java.util.Locale.US))
fun length(minutes: Int) = if (minutes < 60) "$minutes min" else "${minutes / 60} h ${minutes % 60} min"
