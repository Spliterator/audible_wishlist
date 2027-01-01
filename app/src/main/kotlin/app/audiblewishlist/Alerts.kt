package app.audiblewishlist

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.serialization.Serializable

/** When to notify. A null number means that rule is off. */
@Serializable
data class Rules(
    val belowCredit: Boolean = true,
    val priceAtMost: Int? = 800,
    val dropPercent: Int? = 30,
    val joinsPlus: Boolean = true,
    val leavesPlus: Boolean = true,
    val buyableAgain: Boolean = true,
)

@Serializable
data class Alert(val asin: String, val title: String, val text: String, val date: String)

@Serializable
data class PricePoint(val date: String, val price: Int)

const val LEAVING_DAYS = 14L
const val NEWS_DAYS = 14L
const val SALE_DAYS = 30L

/** What a credit costs on the most common plan, one credit a month. */
const val USUAL_CREDIT = 1495

/** Everything the app remembers, apart from the sign-in. */
@Serializable
data class Shelf(
    val books: List<Book> = emptyList(),
    val checkedAt: Long? = null,
    /** Each book's price changes, oldest first. */
    val prices: Map<String, List<PricePoint>> = emptyMap(),
    /** The price chosen for a single book. It replaces the general limit. */
    val targets: Map<String, Int> = emptyMap(),
    val rules: Rules = Rules(),
    val news: List<Alert> = emptyList(),
    /** Plus end dates already announced, so each is announced once. */
    val toldLeaving: Map<String, String> = emptyMap(),
    val sort: Sort = Sort.Added,
    val flipped: Boolean = false,
    /** Ratings as stars, or else as numbers. */
    val stars: Boolean = true,
    /** What a credit costs, going by the Audible plan. Null when that can't be told. */
    val planCredit: Int? = null,
    /** What a credit costs, as typed in the settings. It replaces the plan's. */
    val ownCredit: Int? = null,
    val follows: List<Follow> = emptyList(),
    /** New recordings of owned books. They are in the news but not on the wishlist. */
    val recordings: List<Book> = emptyList(),
) {
    val credit: Int get() = ownCredit ?: planCredit ?: USUAL_CREDIT
}

/** Cheaper to buy with money than with a credit. Every book costs one credit. */
fun Shelf.underCredit(book: Book): Boolean = !book.owned && book.price != null && book.price < credit

fun Book.leavesSoon(today: LocalDate): Boolean =
    plusUntil?.let { ChronoUnit.DAYS.between(today, LocalDate.parse(it)) in 0..LEAVING_DAYS } == true

/**
 * Audible doesn't mark sales, and nearly every member price is below the list price. But the usual member price is never
 * less than half of it, so anything lower is a sale. So is a recent drop of 10% or more.
 */
fun Shelf.onSale(book: Book, today: LocalDate): Boolean {
    val price = book.price ?: return false
    if (book.owned) return false
    if (book.listPrice != null && price * 2 < book.listPrice) return true
    val (before, now) = prices[book.asin].orEmpty().takeLast(2).takeIf { it.size == 2 } ?: return false
    return now.price * 10L <= before.price * 9L && LocalDate.parse(now.date) > today.minusDays(SALE_DAYS)
}

/** Takes in a fresh wishlist. Returns the new shelf and what changed enough to tell about. */
fun Shelf.take(fresh: List<Book>, today: LocalDate, now: Long): Pair<Shelf, List<Alert>> {
    val before = books.associateBy { it.asin }
    val told = toldLeaving.toMutableMap()
    val alerts = fresh.filter { !it.owned }.mapNotNull { book ->
        val old = before[book.asin]
        val texts = buildList {
            // The last known price, so a sale still counts when the book had no price for a while.
            prices[book.asin]?.lastOrNull()?.price?.let { was -> priceNews(book, was)?.let(::add) }
            if (rules.buyableAgain && old?.buyable == false && book.buyable) add("Can be bought again")
            if (rules.joinsPlus && old != null && !old.plus && book.plus) add("Now included in Plus")
            if (rules.leavesPlus && book.leavesSoon(today) && told[book.asin] != book.plusUntil) {
                told[book.asin] = book.plusUntil!!
                add("Leaves Plus after ${shortDate(LocalDate.parse(book.plusUntil))}")
            }
        }
        if (texts.isEmpty()) null else Alert(book.asin, book.title, texts.joinToString(". "), today.toString())
    }
    val renewed = alerts.map { it.asin }.toSet()
    val kept = news.filter { it.asin !in renewed && LocalDate.parse(it.date) > today.minusDays(NEWS_DAYS) }
    val next = copy(
        books = fresh, checkedAt = now, news = alerts + kept, toldLeaving = told,
        prices = prices + fresh.mapNotNull { book ->
            val known = prices[book.asin].orEmpty()
            if (book.price == null || known.lastOrNull()?.price == book.price) null
            else book.asin to known + PricePoint(today.toString(), book.price)
        },
    )
    return next to alerts
}

private fun Shelf.priceNews(book: Book, was: Int): String? {
    val price = book.price ?: return null
    if (price >= was) return null
    val own = targets[book.asin]
    val limit = own ?: rules.priceAtMost
    val reached = limit != null && price <= limit && was > limit
    val dropped = rules.dropPercent != null && (was - price) * 100L >= was * rules.dropPercent.toLong()
    val belowCredit = own == null && rules.belowCredit && price < credit && was >= credit
    return if (reached || dropped || belowCredit) "${money(price)}, was ${money(was)}" + (if (belowCredit) ", now less than a credit" else "") else null
}
