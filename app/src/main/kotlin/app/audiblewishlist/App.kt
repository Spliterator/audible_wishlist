package app.audiblewishlist

import android.app.Application
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient

@Serializable
data class Library(val books: List<Book> = emptyList(), val checkedAt: Long? = null)

private const val DAY = 24 * 60 * 60 * 1000L

open class App : Application() {
    protected open val http by lazy { OkHttpClient.Builder().callTimeout(60, TimeUnit.SECONDS).build() }
    val audible by lazy { Audible(http, noBackupFilesDir) }
    val shelf by lazy { Saved(File(noBackupFilesDir, "shelf.json"), Shelf.serializer(), Shelf()) }
    val library by lazy { Saved(File(noBackupFilesDir, "library.json"), Library.serializer(), Library()) }
    private val changing = Mutex()

    /** Reads the wishlist again, adds what's new in followed series, and returns what else is worth telling. */
    suspend fun check(): List<Alert> = changing.withLock {
        val fresh = audible.wishlist()
        // The wishlist matters more, so without an answer the last known credit price stays.
        val credit = try { audible.creditPrice() } catch (error: IOException) { shelf.value.planCredit }
        var alerts = emptyList<Alert>()
        shelf.update { old ->
            val (next, told) = old.copy(planCredit = credit).take(fresh, LocalDate.now(), System.currentTimeMillis())
            alerts = told
            val inNews = next.news.map { it.asin }.toSet()
            next.copy(recordings = next.recordings.filter { it.asin in inNews })
        }
        shelf.value.follows.forEach { checkFollow(it) }
        alerts
    }

    /** One that fails is tried again at the next check. It doesn't stop the others. */
    private suspend fun checkFollow(follow: Follow) {
        val failed = try { addNew(follow); false } catch (error: SignInNeeded) { throw error } catch (error: IOException) { true }
        change(follow.source) { it.copy(failed = failed) }
    }

    private suspend fun addNew(follow: Follow) {
        val today = LocalDate.now()
        val source = follow.source
        val found = source.publisher?.let { audible.published(it, Order.Newest, 0).first.filter { book -> book.asin !in follow.known } }
            ?: audible.books(audible.series(source.id).filter { it !in follow.known })
        val out = found.filter { it.isOut(today) }
        if (out.any(follow::isNew)) loadLibrary(0)  // Bought since the last look? Then it isn't wanted here.
        for (book in out) {
            if (follow.isNew(book)) take(book, source, today)
            change(source) { it.copy(known = it.known + book.asin) }
        }
    }

    private suspend fun take(book: Book, source: Source, today: LocalDate) {
        val library = library.value.books
        if (book.owned || library.any { it.owned && it.asin == book.asin } || shelf.value.newsBooks.any { it.asin == book.asin }) return
        val owned = book.otherRecordings(library)
        val alert: Alert
        if (owned.isEmpty()) {
            audible.add(book.asin)
            alert = Alert(book.asin, book.title, addedText(source), today.toString())
            shelf.update { it.with(book, today, Instant.now()).news(alert) }
        } else {
            alert = Alert(book.asin, book.title, recordingText(book, owned), today.toString())
            shelf.update { it.copy(recordings = it.recordings + book).news(alert) }
        }
        tellNew(this, alert)
    }

    private fun change(source: Source, how: (Follow) -> Follow) {
        shelf.update { old -> old.copy(follows = old.follows.map { if (it.source.id == source.id) how(it) else it }) }
    }

    /** Everything that's out now counts as known, so only later books are added. */
    suspend fun follow(source: Source) = changing.withLock {
        val today = LocalDate.now()
        val now = source.publisher?.let { audible.published(it, Order.Newest, 0).first } ?: audible.books(audible.series(source.id))
        val follow = Follow(source, today.toString(), now.filter { it.isOut(today) }.map { it.asin }.toSet())
        shelf.update { old -> old.copy(follows = old.follows.filter { it.source.id != source.id } + follow) }
    }

    fun unfollow(source: Source) { shelf.update { old -> old.copy(follows = old.follows.filter { it.source.id != source.id }) } }

    suspend fun add(book: Book) = changing.withLock {
        audible.add(book.asin)
        shelf.update { it.with(book, LocalDate.now(), Instant.now()) }
    }

    suspend fun remove(asin: String) = changing.withLock {
        audible.remove(asin)
        shelf.update { it.without(asin) }
    }

    /** The reply is large, so once a day is enough for showing. */
    suspend fun loadLibrary(maxAge: Long = DAY) {
        if (System.currentTimeMillis() - (library.value.checkedAt ?: 0) < maxAge) return
        val books = audible.library()
        library.update { Library(books, System.currentTimeMillis()) }
    }
}
