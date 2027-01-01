package app.audiblewishlist

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import java.time.LocalDate

@Composable
fun Wishlist(model: AppModel, openBook: (String) -> Unit, askToNotify: () -> Unit) = Theme {
    val shelf by model.shelf.collectAsStateWithLifecycle()
    LaunchedEffect(model.signedIn) { if (model.signedIn) askToNotify() }
    BackHandler(model.page != Page.List) { model.page = Page.List }
    Surface(Modifier.fillMaxSize(), color = Look.background) {
        Box(Modifier.safeDrawingPadding()) {
            when {
                model.page == Page.SignIn -> SignInScreen(model)
                model.page == Page.Discover -> DiscoverScreen(model, shelf)
                model.page == Page.Settings -> SettingsScreen(model, shelf)
                !model.signedIn && shelf.books.isEmpty() -> Welcome(model)
                else -> ListScreen(model, shelf)
            }
        }
    }
    val view = LocalView.current
    SideEffect { view.keepScreenOn = model.samples.now != null }  // The app stops a sample when the screen goes off.
    model.opened?.let(model::find)?.let { BookSheet(it, shelf, model, openBook) }
}

@Composable
private fun Welcome(model: AppModel) = Column(Modifier.fillMaxSize().padding(24.dp), Arrangement.Center) {
    Text("Your Audible wishlist, sorted your way", style = Look.big)
    Spacer(Modifier.height(12.dp))
    Text(
        "Sign in on Amazon's own page. This app doesn't read or keep your password, and it only reads your wishlist, your library and your plan's price. " +
            "It changes your wishlist only when you add a book here or follow a series. " +
            "Amazon will list it as one more \"Audible for iPhone\" among your devices.",
        style = Look.body, color = Look.muted,
    )
    model.problem?.let { Notice(it) }
    Spacer(Modifier.height(24.dp))
    MainButton(if (model.busy) "Signing in" else "Sign in to Audible", Modifier.fillMaxWidth(), !model.busy, model::startSignIn)
}

@Composable
fun Notice(text: String, modifier: Modifier = Modifier) = Text(
    text, modifier.padding(top = 12.dp).fillMaxWidth().background(Look.warning, RoundedCornerShape(8.dp)).padding(12.dp), style = Look.small,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ListScreen(model: AppModel, shelf: Shelf) {
    val today = LocalDate.now()
    val news = remember(shelf.news) { shelf.news.associateBy { it.asin } }
    val sales = remember(shelf.books, shelf.prices, today) { shelf.books.filter { shelf.onSale(it, today) }.map { it.asin }.toSet() }
    val groups = remember(shelf.books, shelf.recordings, shelf.sort, shelf.flipped, shelf.credit, model.query, model.show, news, sales) {
        val books = (if (model.show == Show.News) shelf.newsBooks else shelf.books).filter {
            when (model.show) { Show.All -> true; Show.Credit -> shelf.underCredit(it); Show.Sale -> it.asin in sales; Show.Plus -> it.plus; Show.News -> it.asin in news }
        }
        arrange(books, shelf.sort, shelf.flipped, model.query)
    }
    val list = rememberLazyListState()
    // A new order starts from its top.
    var order by remember { mutableStateOf(Triple(shelf.sort, shelf.flipped, model.show)) }
    LaunchedEffect(shelf.sort, shelf.flipped, model.show) {
        val now = Triple(shelf.sort, shelf.flipped, model.show)
        if (now != order) { order = now; list.scrollToItem(0) }
    }
    Column {
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            SearchField(model.query, { model.query = it }, Modifier.weight(1f))
            IconButton(model::openDiscover, enabled = model.signedIn) { Icon(painterResource(R.drawable.ic_discover), "Discover", tint = Look.text) }
            IconButton({ model.page = Page.Settings }) { Icon(painterResource(R.drawable.ic_settings), "Settings", tint = Look.text) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            Sort.entries.forEach { sort -> Choice(sortLabel(sort, shelf), sort == shelf.sort) { model.sortBy(sort) } }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            Choice("All ${shelf.books.size}", model.show == Show.All) { model.show = Show.All }
            Choice("Under a credit ${shelf.books.count(shelf::underCredit)}", model.show == Show.Credit) { model.show = Show.Credit }
            Choice("Sale ${sales.size}", model.show == Show.Sale) { model.show = Show.Sale }
            Choice("In Plus ${shelf.books.count { it.plus }}", model.show == Show.Plus) { model.show = Show.Plus }
            Choice("Changed ${shelf.newsBooks.count { it.asin in news }}", model.show == Show.News) { model.show = Show.News }
        }
        (model.problem ?: if (!model.signedIn) "You're signed out, so this list isn't being updated." else null)?.let { problem ->
            Column(Modifier.padding(horizontal = 16.dp)) {
                Notice(problem)
                if (!model.signedIn) LinkButton("Sign in to Audible", enabled = !model.busy, onClick = model::startSignIn)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(if (model.busy) "Checking Audible" else checked(shelf.checkedAt), style = Look.tiny, color = Look.muted)
            LinkButton("Check now", enabled = !model.busy && model.signedIn, onClick = model::refresh)
        }
        if (model.show == Show.Credit) Text(
            "Cheaper to buy than to use a credit, at ${money(shelf.credit)} a credit. Settings can change that price.",
            Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp), Look.muted, style = Look.small,
        )
        if (model.show == Show.Sale) Text(
            "More than half off the list price, or down 10% or more in the last $SALE_DAYS days. The usual member discount doesn't count.",
            Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp), Look.muted, style = Look.small,
        )
        if (model.show == Show.News) Text(
            "Price drops, Plus changes, books back on sale and new books from series you follow, from the last $NEWS_DAYS days. Settings has the exact rules.",
            Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp), Look.muted, style = Look.small,
        )
        HorizontalDivider(color = Look.line)
        LazyColumn(Modifier.fillMaxSize(), list) {
            if (groups.isEmpty() && shelf.checkedAt != null) item { Text(nothing(model), Modifier.padding(16.dp), Look.muted, style = Look.body) }
            groups.forEach { group ->
                group.name?.let { name ->
                    stickyHeader(key = "group $name") {
                        Row(Modifier.fillMaxWidth().background(Look.raised).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.SpaceBetween) {
                            Text(name, Modifier.weight(1f), style = Look.body, fontWeight = FontWeight.SemiBold)
                            Text("${group.books.size}", style = Look.small, color = Look.muted)
                        }
                    }
                }
                items(group.books, key = { it.asin }) { book ->
                    BookRow(book, book.asin in sales, news[book.asin], shelf.targets[book.asin], shelf.stars, today, { model.opened = book.asin })
                    HorizontalDivider(color = Look.line)
                }
            }
        }
    }
}

private fun nothing(model: AppModel) = when {
    model.query.isNotBlank() -> "No wishlist book matches \"${model.query.trim()}\"."
    model.show == Show.Credit -> "Every book here costs at least as much as a credit."
    model.show == Show.Sale -> "Nothing on your wishlist is on sale right now."
    model.show == Show.Plus -> "None of your wishlist is in Plus right now."
    model.show == Show.News -> "Nothing changed in the last $NEWS_DAYS days."
    else -> "Your wishlist is empty."
}

private fun sortLabel(sort: Sort, shelf: Shelf): String {
    if (sort != shelf.sort) return sort.label
    if (sort.grouped) return if (shelf.flipped) "${sort.label}, A to Z" else "${sort.label}, most first"
    return "${sort.label}, " + when (sort) {
        Sort.Added -> if (shelf.flipped) "oldest" else "newest"
        Sort.Price -> if (shelf.flipped) "highest" else "lowest"
        Sort.Length -> if (shelf.flipped) "shortest" else "longest"
        else -> if (shelf.flipped) "lowest" else "highest"
    }
}

private fun checked(at: Long?): String {
    val minutes = (System.currentTimeMillis() - (at ?: return "Not checked yet")) / 60_000
    return when {
        minutes < 1 -> "Checked just now"
        minutes < 60 -> "Checked $minutes min ago"
        minutes < 48 * 60 -> "Checked ${minutes / 60} h ago"
        else -> "Checked ${minutes / (24 * 60)} days ago"
    }
}

@Composable
private fun SearchField(text: String, change: (String) -> Unit, modifier: Modifier) {
    val focus = LocalFocusManager.current
    Row(modifier.heightIn(min = 48.dp).background(Look.surface, RoundedCornerShape(10.dp)).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(
            text, change, Modifier.weight(1f).semantics { contentDescription = "Search" }, singleLine = true,
            textStyle = Look.title.copy(color = Look.text, fontWeight = FontWeight.Normal), cursorBrush = SolidColor(Look.text),
            decorationBox = { field ->
                if (text.isEmpty()) Text("Title, author, narrator or series", style = Look.body, color = Look.muted, maxLines = 1)
                field()
            },
        )
        if (text.isNotEmpty()) IconButton({ change(""); focus.clearFocus() }) {
            Icon(painterResource(R.drawable.ic_clear), "Clear search", tint = Look.muted)
        }
    }
}

@Composable
fun Choice(text: String, selected: Boolean, onClick: () -> Unit) = Box(
    Modifier.heightIn(min = 48.dp).selectable(selected, role = Role.RadioButton, onClick = onClick), Alignment.Center,
) {
    Text(
        text, Modifier.background(if (selected) Look.text else Look.raised, RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 7.dp),
        style = Look.small, color = if (selected) Look.background else Look.text, fontWeight = FontWeight.Medium,
    )
}

@Composable
fun BookRow(
    book: Book, sale: Boolean, news: Alert?, target: Int?, stars: Boolean, today: LocalDate, open: () -> Unit, more: @Composable ColumnScope.() -> Unit = {},
) = Row(
    Modifier.fillMaxWidth().clickable(onClick = open).padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp),
) {
    Cover(book, Modifier.size(84.dp))
    Column(Modifier.weight(1f)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(book.title, Modifier.weight(1f), style = Look.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(priceText(book), style = Look.title.copy(fontFeatureSettings = "tnum"), color = if (book.price == null) Look.muted else Look.text)
        }
        Line(book.authors.joinToString(", "))
        if (book.narrators.isNotEmpty()) Line("Read by " + book.narrators.joinToString(", "))
        book.seriesText()?.let { Line(it) }
        Ratings(book, stars, Modifier.padding(top = 3.dp))
        status(book, today)?.let { (text, color) -> Text(text, Modifier.padding(top = 3.dp), color, style = Look.small, fontWeight = FontWeight.Medium) }
        if (sale) book.percentOff()?.let { Text("Sale, $it% off list price", Modifier.padding(top = 3.dp), Look.good, style = Look.small, fontWeight = FontWeight.Medium) }
        // Leaving Plus is already in the line above.
        news?.text?.takeUnless { it.startsWith("Leaves Plus") }?.let { Text(it, Modifier.padding(top = 3.dp), Look.good, style = Look.small, fontWeight = FontWeight.Medium) }
        target?.let { Text("Alert at ${money(it)}", Modifier.padding(top = 3.dp), Look.muted, style = Look.tiny) }
        more()
    }
}

@Composable
private fun Line(text: String) = Text(text, style = Look.small, color = Look.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
fun Cover(book: Book, modifier: Modifier) = AsyncImage(
    book.cover, null, modifier.clip(RoundedCornerShape(4.dp)).background(Look.raised), contentScale = ContentScale.Crop,
)

fun priceText(book: Book) = book.price?.let(::money) ?: "No price"
fun Book.percentOff() = if (price == null || listPrice == null || price >= listPrice) null else (listPrice - price) * 100 / listPrice
fun Book.seriesText() = series?.let { if (number == null) it else "$it, book $number" }

fun status(book: Book, today: LocalDate) = when {
    book.owned -> "You own this" to Look.muted
    book.plusUntil != null -> "In Plus until ${shortDate(LocalDate.parse(book.plusUntil))}" to if (book.leavesSoon(today)) Look.soon else Look.good
    book.plus -> "In Plus" to Look.good
    !book.buyable -> "Not for sale right now" to Look.muted
    else -> null
}
