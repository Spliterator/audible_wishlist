package app.audiblewishlist

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import kotlinx.coroutines.launch

enum class Page { List, Discover, Settings, SignIn }

private const val STALE = 60 * 60 * 1000L

class AppModel(application: Application) : AndroidViewModel(application) {
    private val app = application as App
    val shelf get() = app.shelf.flow
    var signedIn by mutableStateOf(app.audible.signedIn); private set
    val library get() = app.library.flow
    private var shownPage by mutableStateOf(Page.List)
    var page: Page
        get() = shownPage
        set(value) { if (value != shownPage) samples.stop(); shownPage = value }
    var show by mutableStateOf(Show.All)
    var query by mutableStateOf("")
    private var openedAsin by mutableStateOf<String?>(null)
    /** The book whose page is open. Going to another one or closing it stops the sample. */
    var opened: String?
        get() = openedAsin
        set(value) { if (samples.now?.asin != value) samples.stop(); openedAsin = value }
    val samples = SamplePlayer(application) { problem = "The sample couldn't be played" }
    var finds by mutableStateOf<Finds?>(null); private set
    var libraryProblem by mutableStateOf<String?>(null); private set
    /** Similar books, by the book they're similar to. */
    var similar by mutableStateOf<Map<String, List<Book>>>(emptyMap()); private set
    /** Books and series with a change on its way to Audible. */
    var waiting by mutableStateOf<Set<String>>(emptySet()); private set
    /** Books added by hand since the app was opened. These can be undone. */
    var added by mutableStateOf<Set<String>>(emptySet()); private set
    var busy by mutableStateOf(false); private set
    var problem by mutableStateOf<String?>(null); private set
    var signIn: Audible.SignIn? = null; private set

    /** Called each time the app comes to the front. */
    fun shown() {
        signedIn = app.audible.signedIn
        if (!signedIn) return
        CheckWorker.start(app)
        if (System.currentTimeMillis() - (shelf.value.checkedAt ?: 0) > STALE) refresh()
    }

    fun refresh() = work { app.check() }

    fun startSignIn() {
        signIn = Audible.SignIn()
        problem = null
        page = Page.SignIn
    }

    /** Watches where the sign-in page goes. True once it's done with. */
    fun signInAt(address: String): Boolean {
        val attempt = signIn ?: return true
        val code = attempt.codeIn(address) ?: return false
        signIn = null
        page = Page.List
        work {
            app.audible.finish(attempt, code)
            signedIn = true
            CheckWorker.start(app)
            app.check()
        }
        return true
    }

    fun signOut() = work {
        app.audible.signOut()
        CheckWorker.stop(app)
        page = Page.List
    }

    private fun work(what: suspend () -> Unit) {
        if (busy) return
        busy = true
        problem = null
        viewModelScope.launch {
            problem = trouble(what)
            busy = false
        }
    }

    /** Runs it, and returns what went wrong in words, or null. */
    private suspend fun trouble(what: suspend () -> Unit): String? = try {
        what()
        null
    } catch (error: java.net.UnknownHostException) {
        "No internet connection"
    } catch (error: IOException) {
        error.message ?: "Couldn't reach Audible"
    } finally {
        signedIn = app.audible.signedIn
    }

    /** Any book the app knows about, on the wishlist or not. */
    fun find(asin: String): Book? = (shelf.value.newsBooks.asSequence() + finds?.books.orEmpty() + similar.values.flatten() + library.value.books)
        .find { it.asin == asin }

    fun openDiscover() {
        page = Page.Discover
        added = emptySet()
        loadLibrary()
    }

    private fun loadLibrary() { viewModelScope.launch { libraryProblem = trouble { app.loadLibrary() } } }

    fun discover(source: Source, order: Order = finds?.order ?: Order.Newest) {
        val now = finds
        if (now?.source == source && now.order == order) return
        samples.stop()
        // All of a series is here already, so only the order changes.
        finds = if (now?.source == source && source.publisher == null && !now.loading) now.copy(order = order) else Finds(source, order)
        more()
    }

    /** Loads the next page, unless it's on its way. */
    fun more() {
        val start = finds ?: return
        val page = start.next ?: return
        if (start.loading) return
        finds = start.copy(loading = true, problem = null)
        viewModelScope.launch {
            var found = emptyList<Book>()
            var next: Int? = null
            val trouble = trouble {
                val publisher = start.source.publisher
                if (publisher == null) found = app.audible.books(app.audible.series(start.source.id))
                else app.audible.published(publisher, start.order, page).let { (books, more) -> found = books; if (more) next = page + 1 }
            }
            val now = finds
            if (now?.source != start.source || now.order != start.order) return@launch  // Something else was picked meanwhile.
            finds = if (trouble != null) now.copy(loading = false, problem = trouble)
            else now.copy(books = now.books + found, next = next, loading = false)
        }
    }

    fun retryDiscover() {
        if (libraryProblem != null) loadLibrary()
        more()
    }

    fun loadSimilar(asin: String) {
        if (asin in similar || !signedIn) return
        viewModelScope.launch { trouble { similar = similar + (asin to app.audible.similar(asin)) } }
    }

    fun add(book: Book) = change(book.asin) { app.add(book); added = added + book.asin }
    fun undo(book: Book) = change(book.asin) { app.remove(book.asin); added = added - book.asin }
    fun follow(source: Source) = change(source.id) { app.follow(source) }
    fun unfollow(source: Source) = app.unfollow(source)

    /** Unlike `work`, several of these can run at once. */
    private fun change(id: String, what: suspend () -> Unit) {
        if (id in waiting) return
        waiting = waiting + id
        problem = null
        viewModelScope.launch {
            trouble(what)?.let { problem = it }
            waiting = waiting - id
        }
    }

    override fun onCleared() = samples.stop()

    /** Tapping the current sort turns it around. */
    fun sortBy(sort: Sort) { app.shelf.update { it.copy(sort = sort, flipped = it.sort == sort && !it.flipped) } }
    fun showStars(stars: Boolean) { app.shelf.update { it.copy(stars = stars) } }
    fun setOwnCredit(price: Int?) { app.shelf.update { it.copy(ownCredit = price) } }
    fun setRules(rules: Rules) { app.shelf.update { it.copy(rules = rules) } }
    fun setTarget(asin: String, price: Int?) {
        app.shelf.update { it.copy(targets = if (price == null) it.targets - asin else it.targets + (asin to price)) }
    }
}
