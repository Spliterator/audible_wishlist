package app.audiblewishlist

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp

private const val FIVE = "★★★★★"

/** One site's rating of a book. */
class Score(val site: String, val value: Double, val count: Int, val color: Color) {
    val text get() = "%s %.1f (%,d)".format(site, value, count)
    val spoken get() = "%s %.1f out of 5, %,d ratings".format(site, value, count)
}

fun scores(book: Book) = listOfNotNull(
    book.rating?.let { Score("Audible", it, book.ratings, Look.audible) },
    book.goodreads?.let { Score("Goodreads", it, book.goodreadsRatings, Look.goodreads) },
)

/** Both ratings side by side, as stars or as numbers. They wrap when the text is large. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Ratings(book: Book, stars: Boolean, modifier: Modifier = Modifier) = FlowRow(modifier, Arrangement.spacedBy(12.dp)) {
    scores(book).forEach { if (stars) Stars(it) else Text(it.text, style = Look.tiny) }
}

/** Five stars filled as far as the rating goes, then how many people rated it. */
@Composable
fun Stars(score: Score) = Row(
    Modifier.clearAndSetSemantics { contentDescription = score.spoken }, Arrangement.spacedBy(5.dp), Alignment.CenterVertically,
) {
    Box {
        Text(FIVE, style = Look.stars, color = Look.outline, maxLines = 1)
        Text(FIVE, Modifier.drawWithContent {
            clipRect(right = size.width * (score.value / 5).toFloat()) { this@drawWithContent.drawContent() }
        }, score.color, style = Look.stars, maxLines = 1)
    }
    Text("(%,d)".format(score.count), style = Look.tiny, color = Look.muted)
}
