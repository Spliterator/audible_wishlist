package app.audiblewishlist

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.time.LocalDate

@Composable
fun Top(title: String, back: () -> Unit) = Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
    IconButton(back) { Icon(painterResource(R.drawable.ic_back), "Back", tint = Look.text) }
    Text(title, style = Look.title)
}

/** Amazon's own sign-in page. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SignInScreen(model: AppModel) = Column(Modifier.fillMaxSize()) {
    Top("Sign in to Audible") { model.page = Page.List }
    val page = model.signIn?.page ?: return@Column
    AndroidView(
        { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                        request.isForMainFrame && model.signInAt(request.url.toString())
                    // Some redirects only show up here.
                    override fun onPageStarted(view: WebView, url: String, icon: Bitmap?) { if (model.signInAt(url)) view.stopLoading() }
                }
                loadUrl(page)
            }
        },
        Modifier.fillMaxSize(),
        onRelease = {
            it.destroy()
            CookieManager.getInstance().removeAllCookies(null)  // The app keeps its own login, not Amazon's website one.
        },
    )
}

@Composable
fun SettingsScreen(model: AppModel, shelf: Shelf) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
    val rules = shelf.rules
    Top("Settings") { model.page = Page.List }
    Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(4.dp)) {
        Text("Ratings", style = Look.title)
        Rule("Show as stars", shelf.stars, model::showStars)
        if (shelf.stars) Row(Modifier.padding(bottom = 16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Text("★ Audible", color = Look.audible, style = Look.small)
            Text("★ Goodreads", color = Look.goodreads, style = Look.small)
        }
        Text("Credits", style = Look.title)
        Text(
            if (shelf.planCredit != null) "A credit costs ${money(shelf.planCredit)} on your Audible plan."
            else "Your Audible plan doesn't say what a credit costs, so this assumes ${money(USUAL_CREDIT)}, the usual monthly plan.",
            style = Look.body, color = Look.muted,
        )
        NumberRule("Use my own credit price", "$", "", shelf.ownCredit?.let { it / 100.0 }, (shelf.planCredit ?: USUAL_CREDIT) / 100.0) { value ->
            model.setOwnCredit(value?.let { Math.round(it * 100).toInt() })
        }
        Spacer(Modifier.height(16.dp))
        Text("Alerts", style = Look.title)
        Text("Checked twice a day. Tap a book to give it its own price limit.", style = Look.body, color = Look.muted)
        Spacer(Modifier.height(8.dp))
        Rule("Price falls below a credit (${money(shelf.credit)})", rules.belowCredit) { model.setRules(rules.copy(belowCredit = it)) }
        NumberRule("Price falls to this or less", "$", "", rules.priceAtMost?.let { it / 100.0 }, 8.0) { value ->
            model.setRules(rules.copy(priceAtMost = value?.let { Math.round(it * 100).toInt() }))
        }
        NumberRule("Price drops by at least", "", "%", rules.dropPercent?.toDouble(), 30.0) { value ->
            model.setRules(rules.copy(dropPercent = value?.toInt()?.coerceIn(1, 100)))
        }
        Rule("A book joins Plus", rules.joinsPlus) { model.setRules(rules.copy(joinsPlus = it)) }
        Rule("A book leaves Plus within $LEAVING_DAYS days", rules.leavesPlus) { model.setRules(rules.copy(leavesPlus = it)) }
        Rule("A book can be bought again", rules.buyableAgain) { model.setRules(rules.copy(buyableAgain = it)) }
        Spacer(Modifier.height(16.dp))
        Text("Following", style = Look.title)
        Text(
            if (shelf.follows.isEmpty()) "Follow a series on a book's page or in Discover, and its new books are added to your wishlist automatically."
            else "New books from these are added to your wishlist automatically, with a notification. New recordings of books you own only get the notification.",
            style = Look.body, color = Look.muted,
        )
        shelf.follows.sortedBy { it.source.name.lowercase() }.forEach { follow ->
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(follow.source.name, style = Look.body)
                    if (follow.failed) Text("Couldn't be checked last time", style = Look.small, color = Look.soon)
                }
                LinkButton("Unfollow") { model.unfollow(follow.source) }
            }
        }
        Spacer(Modifier.height(16.dp))
        model.problem?.let { Notice(it) }
        if (model.signedIn) QuietButton("Sign out of Audible", Modifier.fillMaxWidth(), !model.busy, model::signOut)
        Text("Audible Wishlist ${BuildConfig.VERSION_NAME}", Modifier.padding(vertical = 16.dp), Look.muted, style = Look.tiny)
    }
}

@Composable
private fun Rule(text: String, on: Boolean, change: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Text(text, Modifier.weight(1f).padding(end = 12.dp), style = Look.body)
    Switch(on, change, Modifier.semantics { contentDescription = text })
}

@Composable
private fun NumberRule(text: String, before: String, after: String, value: Double?, usual: Double, change: (Double?) -> Unit) {
    var typed by remember { mutableStateOf(plain(value ?: usual)) }
    Rule(text, value != null) { on -> change(if (on) amount(typed) ?: usual.also { typed = plain(it) } else null) }
    if (value != null) NumberField(typed, before, after, text) { typed = it; amount(it)?.let(change) }
}

@Composable
private fun NumberField(typed: String, before: String, after: String, label: String, change: (String) -> Unit) = OutlinedTextField(
    typed, change, Modifier.width(140.dp).semantics { contentDescription = "$label, amount" }, singleLine = true,
    prefix = { Text(before) }, suffix = { Text(after) }, isError = amount(typed) == null,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
)

private fun plain(value: Double) = if (value % 1 == 0.0) "${value.toInt()}" else "%.2f".format(value)
fun amount(typed: String) = typed.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it < 10_000 }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookSheet(book: Book, shelf: Shelf, model: AppModel, openBook: (String) -> Unit) = ModalBottomSheet(
    { model.opened = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Look.surface,
) {
    val listed = shelf.books.any { it.asin == book.asin }
    val target = shelf.targets[book.asin]
    var typed by remember(book.asin) { mutableStateOf(target?.let { plain(it / 100.0) }.orEmpty()) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Cover(book, Modifier.size(120.dp))
            Column {
                Text(book.title, style = Look.title)
                book.subtitle?.let { Text(it, style = Look.small, color = Look.muted) }
                status(book, LocalDate.now())?.let { (text, color) -> Text(text, color = color, style = Look.small) }
            }
        }
        model.problem?.let { Notice(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) { AddButton(book, shelf, model); SampleButton(book, model) }
        if (!listed) shelf.news.find { it.asin == book.asin }?.let { Text(it.text, style = Look.small, color = Look.good) }
        Fact("Author", book.authors.joinToString(", "))
        Fact("Narrator", book.narrators.joinToString(", "))
        Fact("Series", book.seriesText())
        Fact("Length", book.minutes?.let(::length))
        Fact("Released", book.released)
        scores(book).forEach { score ->
            if (shelf.stars) Row { Text(score.site, Modifier.width(96.dp), Look.muted, style = Look.small); Stars(score) }
            else Fact(score.site, "%.1f (%,d)".format(score.value, score.count))
        }
        Fact("Price", book.price?.let { price -> money(price) + (book.listPrice?.takeIf { it > price }?.let { ", list price ${money(it)}" } ?: "") })
        if (book.price != null && !book.owned && book.price != shelf.credit) Fact(
            "Credit", if (book.price < shelf.credit) "${money(shelf.credit - book.price)} more than the price" else "Saves ${money(book.price - shelf.credit)}",
        )
        Fact("Lowest seen", shelf.prices[book.asin]?.minByOrNull { it.price }?.let { "${money(it.price)} on ${shortDate(LocalDate.parse(it.date))}" })
        book.summary?.let(::plainText)?.let { Text(it, style = Look.body, color = Look.muted) }
        if (listed && !book.owned) {
            Text("Tell me when it costs this or less", style = Look.body)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NumberField(typed, "$", "", "Price limit") { typed = it }
                val cents = amount(typed)?.let { Math.round(it * 100).toInt() }
                QuietButton(if (cents != null && cents == target) "Set" else "Set limit", enabled = cents != null && cents != target) { model.setTarget(book.asin, cents) }
                if (target != null) LinkButton("Remove") { model.setTarget(book.asin, null); typed = "" }
            }
        }
        book.sources().forEach { FollowRow(it, shelf, model) }
        MoreLikeThis(book, shelf, model)
        MainButton("Open in Audible", Modifier.fillMaxWidth()) { openBook(book.asin) }
    }
}

@Composable
private fun Fact(name: String, value: String?) {
    if (value.isNullOrEmpty()) return
    Row {
        Text(name, Modifier.width(96.dp), style = Look.small, color = Look.muted)
        Text(value, style = Look.small)
    }
}
