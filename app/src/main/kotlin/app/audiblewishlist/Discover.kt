package app.audiblewishlist

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What Discover has loaded for one source and order. */
data class Finds(val source: Source, val order: Order, val books: List<Book> = emptyList(), val next: Int? = 0, val loading: Boolean = false, val problem: String? = null)

/** A whole series is loaded at once and sorted here. A publisher's pages come sorted from Audible. */
fun Finds.sorted(): List<Book> = if (source.publisher != null) books else when (order) {
    Order.Newest -> books.sortedByDescending { it.released }
    Order.Popular -> books.sortedByDescending { it.ratings }
    Order.Top -> books.sortedWith(compareByDescending<Book> { it.rating ?: 0.0 }.thenByDescending { it.ratings })
}

/** Leaves out what's owned, wishlisted or can't be had. `keep` stay, so a book just added can be undone. */
fun wanted(books: List<Book>, library: List<Book>, wishlist: List<Book>, keep: Set<String>, today: LocalDate): List<Book> {
    val have = (library.filter { it.owned } + wishlist).map { it.asin }.toSet() - keep
    return books.distinctBy { it.asin }.filter { !it.owned && it.asin !in have && it.isOut(today) }
}

@Composable
fun DiscoverScreen(model: AppModel, shelf: Shelf) {
    val library by model.library.collectAsStateWithLifecycle()
    val sources = remember(library, shelf.books) { sources(library.books.filter { it.owned } + shelf.books) }
    val finds = model.finds
    LaunchedEffect(sources.firstOrNull(), library.checkedAt) { if (model.finds == null && library.checkedAt != null) sources.firstOrNull()?.let(model::discover) }
    val today = LocalDate.now()
    val books = remember(finds, library, shelf.books, model.added) {
        finds?.let { wanted(it.sorted(), library.books, shelf.books, model.added, today) }.orEmpty()
    }
    val list = rememberLazyListState()
    LaunchedEffect(finds?.source, finds?.order) { list.scrollToItem(0) }
    Column(Modifier.fillMaxSize()) {
        Top("Discover") { model.page = Page.List }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(sources, key = { it.id }) { source -> Choice(source.name, source.id == finds?.source?.id) { model.discover(source) } }
        }
        if (finds != null) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
                Order.entries.forEach { order -> Choice(order.label, order == finds.order) { model.discover(finds.source, order) } }
            }
            Column(Modifier.padding(horizontal = 16.dp)) { FollowRow(finds.source, shelf, model) }
        }
        (model.libraryProblem ?: finds?.problem ?: model.problem)?.let { Notice(it, Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp)) }
        HorizontalDivider(color = Look.line)
        LazyColumn(Modifier.fillMaxSize(), list) {
            items(books, key = { it.asin }) { book ->
                BookRow(book, false, null, null, shelf.stars, today, { model.opened = book.asin }) {
                    Text("Released ${longDate(LocalDate.parse(book.released))}", style = Look.small, color = Look.muted)
                    book.otherRecordings(library.books).firstOrNull()?.let {
                        Text("You own another recording, read by ${it.narrators.joinToString(", ")}", style = Look.small, color = Look.muted)
                    }
                    BookActions(book, shelf, model, Modifier.padding(top = 6.dp))
                }
                HorizontalDivider(color = Look.line)
            }
            item {  // No key: the list would hold on to this line while books come in above it.
                // Composed only once it's scrolled to.
                if (finds?.next != null && finds.problem == null) LaunchedEffect(finds.source, finds.order, finds.next) { model.more() }
                val text = when {
                    model.libraryProblem != null || finds?.problem != null -> null
                    finds == null && library.checkedAt != null -> "No series to show yet. Books in your library or on your wishlist bring theirs here."
                    finds == null || finds.next != null -> "Loading"
                    books.isEmpty() -> "You own or have wishlisted everything here."
                    else -> null
                }
                if (text != null) Text(text, Modifier.padding(16.dp), Look.muted, style = Look.body)
                else if (model.libraryProblem != null || finds?.problem != null) LinkButton("Try again", Modifier.padding(horizontal = 16.dp)) { model.retryDiscover() }
            }
        }
    }
}

private fun longDate(date: LocalDate) = date.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US))

/** "Following" says what it does, since it changes the wishlist later on its own. */
@Composable
fun FollowRow(source: Source, shelf: Shelf, model: AppModel) {
    val following = shelf.follows.any { it.source.id == source.id }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(
            if (following) "New ${source.name} books go on your wishlist" else "Add new ${source.name} books automatically",
            Modifier.weight(1f).padding(end = 12.dp), Look.muted, style = Look.small,
        )
        val waiting = source.id in model.waiting
        LinkButton(if (waiting) "One moment" else if (following) "Unfollow" else "Follow", enabled = !waiting && model.signedIn) {
            if (following) model.unfollow(source) else model.follow(source)
        }
    }
}

/** They wrap when the text is large. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BookActions(book: Book, shelf: Shelf, model: AppModel, modifier: Modifier = Modifier) = FlowRow(
    modifier, Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically,
) { AddButton(book, shelf, model); SampleButton(book, model) }

@Composable
private fun AddButton(book: Book, shelf: Shelf, model: AppModel) {
    val waiting = book.asin in model.waiting
    val there = shelf.books.any { it.asin == book.asin }
    if (!there) SmallButton(if (waiting) "One moment" else "Add to wishlist", solid = true, enabled = !waiting && model.signedIn) { model.add(book) }
    else if (book.asin in model.added) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("On wishlist", style = Look.small, color = Look.good)
        SmallButton(if (waiting) "One moment" else "Undo", enabled = !waiting && model.signedIn) { model.undo(book) }
    }
}

@Composable
private fun SampleButton(book: Book, model: AppModel) {
    if (book.sample == null) return
    val now = model.samples.now?.takeIf { it.asin == book.asin }
    SmallButton(if (now == null) "Play sample" else if (now.loading) "Loading sample" else "Stop sample") { model.samples.toggle(book) }
}

/** Similar books on a book's page. Without an answer there's simply no such row. */
@Composable
fun MoreLikeThis(book: Book, shelf: Shelf, model: AppModel) {
    val library by model.library.collectAsStateWithLifecycle()
    LaunchedEffect(book.asin) { model.loadSimilar(book.asin) }
    val books = wanted(model.similar[book.asin].orEmpty(), library.books, shelf.books, model.added, LocalDate.now())
    if (books.isEmpty()) return
    Text("More like this", style = Look.title)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(books, key = { it.asin }) { other ->
            Column(Modifier.width(104.dp).clickable { model.opened = other.asin }) {
                Cover(other, Modifier.size(104.dp))
                Text(other.title, Modifier.padding(top = 4.dp), style = Look.small, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
