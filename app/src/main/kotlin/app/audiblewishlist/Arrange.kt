package app.audiblewishlist

enum class Sort(val label: String, val grouped: Boolean = false) {
    Added("Added"), Price("Price"), Audible("Audible"), Goodreads("Goodreads"),
    Franchise("Franchise", true), Narrator("Narrator", true), Author("Author", true), Length("Length"),
}

enum class Show { All, Credit, Sale, Plus, News }

/** `name` is null in a plain list. */
data class Group(val name: String?, val books: List<Book>)

private const val NONE = "Not in a series"

/**
 * The list as shown. Books without the sorted value come last, whichever way it runs. Groups run from most books to
 * fewest, or A to Z when `flipped`.
 */
fun arrange(books: List<Book>, sort: Sort, flipped: Boolean = false, query: String = ""): List<Group> {
    val words = query.lowercase().split(' ').filter(String::isNotBlank)
    val found = books.filter { book ->
        val text = (listOfNotNull(book.title, book.subtitle, book.series, book.franchise) + book.authors + book.narrators).joinToString(" ").lowercase()
        words.all { it in text }
    }
    if (found.isEmpty()) return emptyList()
    return when (sort) {
        Sort.Added -> plain(found.sortedWith(by(!flipped) { it.added }))
        Sort.Price -> plain(found.sortedWith(by(flipped) { it.price }))
        Sort.Length -> plain(found.sortedWith(by(!flipped) { it.minutes }))
        Sort.Audible -> plain(found.sortedWith(by(!flipped, Book::rating).thenByDescending { it.ratings }))
        Sort.Goodreads -> plain(found.sortedWith(by(!flipped, Book::goodreads).thenByDescending { it.goodreadsRatings }))
        Sort.Franchise -> groups(found, flipped) { listOfNotNull(it.franchise) }
        Sort.Narrator -> groups(found, flipped, Book::narrators)
        Sort.Author -> groups(found, flipped, Book::authors)
    }
}

private fun plain(books: List<Book>) = listOf(Group(null, books))

private fun <T : Comparable<T>> by(down: Boolean, value: (Book) -> T?): Comparator<Book> =
    compareBy(if (down) nullsLast(reverseOrder<T>()) else nullsLast(naturalOrder<T>()), value)

/** Puts each book in one group. With several names, it's the name that has the most books here. */
private fun groups(books: List<Book>, byName: Boolean, names: (Book) -> List<String>): List<Group> {
    val counts = books.flatMap { names(it).distinct() }.groupingBy { it }.eachCount()
    val inSeries = compareBy<Book, String?>(nullsLast(naturalOrder())) { it.series }
        .thenBy(nullsLast(naturalOrder())) { it.number?.substringBefore('-')?.toDoubleOrNull() }.thenBy { it.title }
    val order = if (byName) compareBy<Group> { it.name?.lowercase() } else compareByDescending<Group> { it.books.size }.thenBy { it.name?.lowercase() }
    return books.groupBy { book -> names(book).maxByOrNull(counts::getValue) ?: NONE }
        .map { (name, group) -> Group(name, group.sortedWith(inSeries)) }
        .sortedWith(compareBy<Group> { it.name == NONE }.then(order))
}
