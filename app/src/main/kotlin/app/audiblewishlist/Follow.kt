package app.audiblewishlist

import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.serialization.Serializable

private const val PUBLISHER = "publisher:"
private const val LATE_DAYS = 30L

/** Where books come from: a series, or a whole publisher that makes up a franchise. */
@Serializable
data class Source(val id: String, val name: String) {
    /** Null for a series. */
    val publisher: String? get() = if (id.startsWith(PUBLISHER)) id.removePrefix(PUBLISHER) else null
}

/** A source whose new books go on the wishlist. */
@Serializable
data class Follow(
    val source: Source,
    val since: String,
    /** Books already dealt with. A book the user took off the wishlist is in here, so it isn't added again. */
    val known: Set<String> = emptySet(),
    val failed: Boolean = false,
)

fun Book.sources(): List<Source> = listOfNotNull(
    if (seriesId != null && series != null) Source(seriesId, series) else null,
    FRANCHISES[publisher]?.let { Source(PUBLISHER + publisher, it) },
)

/** Every series and franchise among these books, the ones with most books first. */
fun sources(books: List<Book>): List<Source> = books.distinctBy { it.asin }.flatMap(Book::sources).groupBy { it.id }.values
    .sortedWith(compareByDescending<List<Source>> { it.size }.thenBy { it[0].name.lowercase() }).map { it[0] }

/** Audible dates its placeholders for future books 2200. */
fun Book.isOut(today: LocalDate): Boolean = (buyable || plus || owned) && released != null && LocalDate.parse(released) <= today

/** False for an old book that Audible only now files under the series. */
fun Follow.isNew(book: Book): Boolean = LocalDate.parse(book.released!!) >= LocalDate.parse(since).minusDays(LATE_DAYS)

private fun plain(text: String) = text.lowercase().filter(Char::isLetterOrDigit)

/** The owned recordings of the same book: same title, and an author in common. */
fun Book.otherRecordings(library: List<Book>): List<Book> {
    val people = authors.map(::plain).toSet()
    return library.filter { it.owned && it.asin != asin && plain(it.title) == plain(title) && it.authors.any { name -> plain(name) in people } }
}

private fun Book.readers() = if (narrators.isEmpty()) "someone unnamed" else narrators.joinToString(", ")
fun addedText(source: Source) = "New in ${source.name}, added to your wishlist"
/** A different narrator is the reason to want another recording, so the same one is said outright. */
fun recordingText(book: Book, owned: List<Book>): String =
    if (owned.any { it.narrators.map(::plain).toSet() == book.narrators.map(::plain).toSet() }) "Re-release of a book you own, with the same narrator (${book.readers()})"
    else "New recording, read by ${book.readers()}. You own the one read by ${owned.first().readers()}"

fun Shelf.news(alert: Alert) = copy(news = listOf(alert) + news.filter { it.asin != alert.asin })

/** The wishlist with one more book, until the next check brings Audible's own list. */
fun Shelf.with(book: Book, today: LocalDate, now: Instant): Shelf = if (books.any { it.asin == book.asin }) this else copy(
    books = books + book.copy(added = now.truncatedTo(ChronoUnit.SECONDS).toString()),
    prices = if (book.price == null || book.asin in prices) prices else prices + (book.asin to listOf(PricePoint(today.toString(), book.price))),
)

fun Shelf.without(asin: String): Shelf = copy(books = books.filter { it.asin != asin })

/** What "Changed" can show: the wishlist, and new recordings that aren't on it. */
val Shelf.newsBooks: List<Book> get() = (books + recordings).distinctBy { it.asin }
