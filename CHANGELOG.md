# Changelog

All notable changes. The format is [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and versions follow
[Semantic Versioning](https://semver.org/).

To release: raise `versionCode` and `versionName` in `app/build.gradle.kts`, move the notes from Unreleased to the new version,
run the tests, build with `gradlew assembleRelease`, install and try it on the phone, commit, tag `vX.Y.Z`.

## [Unreleased]

## [0.1.0] - 2026-12-26

### Added

- The Audible wishlist with covers, prices, authors, narrators, series, and Audible and Goodreads ratings.
- Sorting by date added, price, either rating or length, and grouping by franchise, narrator or author. Search.
- What's in Plus and until when, what you own, and what isn't for sale.
- Notifications for price limits (for all books or one), big price drops, books joining or leaving Plus, and books that can be bought again.
- The lowest price seen since the app was installed.
