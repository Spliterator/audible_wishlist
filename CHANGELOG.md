# Changelog

All notable changes. The format is [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and versions follow
[Semantic Versioning](https://semver.org/).

To release: raise `versionCode` and `versionName` in `app/build.gradle.kts`, move the notes from Unreleased to the new version,
run the tests, build with `gradlew assembleRelease`, install and try it on the phone, commit, tag `vX.Y.Z`,
push, and add the APK to a GitHub release. Build it on the same PC every time: only the same signing key can update installed apps.

## [Unreleased]

## [0.4.1] - 2027-01-01

### Changed

- New icon, headphones around a heart, so it no longer looks like the Audiobook Notes icon.

## [0.4.0] - 2026-12-26

### Added

- "Under a credit" shows only the books that cost less than one of your credits. A book's own page says how much a credit saves or costs.
- An alert when a book's price falls below a credit. It's on by default, and a book's own price limit replaces it.
- The credit price comes from your Audible plan, or is $14.95 when that can't be told. You can type your own in the settings.

## [0.3.0] - 2026-12-26

### Added

- "Sale" shows only the books that are cheaper than usual: more than half off the list price, or down 10% or more in the last
  30 days. The usual member discount doesn't count, since nearly every book has it. Books on sale also say so in the list.

## [0.2.0] - 2026-12-26

### Added

- Ratings show as stars: orange for Audible, green for Goodreads. "Show as stars" in the settings switches back to numbers.

### Changed

- The app is now called Audible Wishlist.
- "News" is now "Changed", and says what it lists.
- The bell is now a settings button, since it holds more than alerts.

### Fixed

- Descriptions no longer show HTML codes such as `</p>`.

## [0.1.0] - 2026-12-26

### Added

- The Audible wishlist with covers, prices, authors, narrators, series, and Audible and Goodreads ratings.
- Sorting by date added, price, either rating or length, and grouping by franchise, narrator or author. Search.
- What's in Plus and until when, what you own, and what isn't for sale.
- Notifications for price limits (for all books or one), big price drops, books joining or leaving Plus, and books that can be bought again.
- The lowest price seen since the app was installed.
