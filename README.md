# Audible Wishlist

[![CI](https://github.com/Spliterator/audible_wishlist/actions/workflows/ci.yml/badge.svg)](https://github.com/Spliterator/audible_wishlist/actions/workflows/ci.yml)

An Android app for a long Audible wishlist. It sorts and groups the list in ways Audible doesn't, and tells you when something changes.

<p>
  <img src="docs/screenshots/list.png" width="24%" alt="The wishlist with prices and star ratings">
  <img src="docs/screenshots/franchise.png" width="24%" alt="The wishlist grouped by franchise">
  <img src="docs/screenshots/book.png" width="24%" alt="One book, with its details and its own price limit">
  <img src="docs/screenshots/changed.png" width="24%" alt="Books with a price drop or a Plus change">
</p>

The books and covers in these pictures are made up.

- **Sort** by date added, price, Audible rating, Goodreads rating or length. **Group** by franchise, narrator or author.
  Tap the current one again to turn it around.
- **Search** titles, authors, narrators and series.
- **Under a credit** shows only the books that cost less than one of your credits. The app works out that price from your Audible
  plan, and you can type your own.
- **Sale** shows only the books that are cheaper than the usual member price.
- **See** what's in Plus, when it leaves, what you own and what isn't for sale.
- **Alerts**, checked twice a day: a price below a credit, a price limit for all books or for one, a big price drop, a book joining or leaving Plus,
  a book that can be bought again. **Changed** lists the last two weeks of them.
- **Samples** play right in the app.
- **Discover** shows what you don't have yet from each series and franchise you read, by newest, popular or top rated, and adds books to
  your wishlist. A book's own page has similar ones.
- **Follow** a series, or all of Warhammer, and each new book is added to your wishlist once it's out, with a notification. For a new
  recording of a book you own, you only get the notification, which says whether the narrator is a different one.
- **Ratings** as stars (orange for Audible, green for Goodreads) or as numbers.

Alerts, ratings, the credit price and what you follow are set behind the button beside the search box.

It reads your wishlist, your library and your plan's price. It changes your wishlist only when you add a book here or follow a series.
To remove a book, use Audible. Works with audible.com (US) accounts.

## Setting it up

1. Download the APK from [Releases](https://github.com/Spliterator/audible_wishlist/releases/latest) and open it on the phone (Android 13 or
   later). Android asks to allow installs from that source.
2. Open it and sign in on Amazon's page. Amazon then lists one more "Audible for iPhone" under your devices.
3. Allow notifications.

"Sign out of Audible" in the settings takes that device off the account again.

## Building

Needs JDK 21 (`JAVA_HOME`) and the Android SDK (platform 37.2), with `sdk.dir=...` in `local.properties`.

- `gradlew testDebugUnitTest` runs the tests. `WISHLIST_SHOTS=<folder>` also saves a picture of each screen. The ones above
  come from there.
- `gradlew assembleRelease` builds the app, signed with your own debug key. It can't update an app installed from Releases,
  which has another key: uninstall that one first.

## Good to know

This is a personal project, not made or approved by Audible, Amazon or Goodreads. It uses the interface of Audible's own apps, which
isn't documented and can change at any time. Your login stays in the app's private storage on your phone and only goes to Amazon and
Audible.

Thanks to [mkb79/Audible](https://github.com/mkb79/Audible), whose documentation and Python code show how signing in works.

## License

[MIT](LICENSE)
