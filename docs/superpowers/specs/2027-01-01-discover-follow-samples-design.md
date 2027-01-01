# Samples, Discover and following a series

Approved 2027-01-01. The point: never miss a book, without browsing Audible for it.

## What it does

- **Samples:** Play/Stop on a book's page and in Discover. Stops when the app is left. The screen stays on meanwhile.
- **Discover:** a tab for each series and franchise in the library or wishlist, most books first. Sorted by newest, popular or top rated.
  Hides owned and wishlisted books, and ones that can't be had. Each row can play a sample and be added, with undo.
- **More like this:** similar books on a book's page.
- **Follow:** any series, or all of a franchise (Warhammer). The twice-daily check adds a book once it is out, with one notification each.
  Never the back catalog. A book that was removed again stays removed.
- **New recordings:** a new book with the title and an author of an owned one is not added. The notification names both narrators,
  because a different narrator is the reason to want it. "Changed" lists it, with a button to add it.

## Approaches

1. **On the phone, in the existing twice-daily check (chosen).** No server, and the login stays on the phone. Up to 12 hours late.
2. A job on a server with push messages. Faster, but it needs the Audible login elsewhere, and other people couldn't use the app.
3. Searching by keyword for new books. Needs no series ID, but finds translations and unrelated books.

## Calls

- "New" means: not there when the series was followed, and released no more than 30 days before that. So an old book that Audible
  files under the series later isn't added.
- Placeholders (dated 2200) and pre-orders wait for their release date.
- A series that can't be checked says so in the settings, and doesn't stop the rest of the check.
- Not included: removing any wishlist book from the app (only undo), and general recommendations (Audible's call for them is gone).
