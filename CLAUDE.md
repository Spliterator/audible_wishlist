# audible_wishlist

Android app for an Audible wishlist. See `README.md` for use and `DESIGN.md` for the look.

Facts checked against the live service on 2026-12-26:

- **Wishlist:** `GET api.audible.com/1.0/wishlist`, at most 50 per page, pages count from **0**. The header is `x-amz-access-token`.
  `Authorization: Bearer` gives a 400.
- **Goodreads:** Audible sends the ratings itself with response group `goodreads_ratings`. Some books have none. No scraping needed.
- **Price:** `price.lowest_price` is the member's cash price, `list_price` the full one. Neither is there when a book isn't for sale.
- **Credit price:** `GET /1.0/customer/information?response_groups=subscription_details_premium` has `next_bill_amount` but no number of
  credits, so `PLANS` in `Audible.kt` maps the bill to credits. Extra-credit bundles aren't in it. Every book had `credit_price` 1.
- **Sales:** nothing in the reply marks one (`type` is always `member`, badges are null). 103 of 105 books were 10 to 50% below list,
  never under half, so `onSale` in `Alerts.kt` counts less than half, or a recent drop.
- **Plus:** `customer_rights.is_consumable` without `is_consumable_indefinitely`. `is_consumable_until` is the last day, 2099 means no end.
  `is_consumable_indefinitely` means owned. The `plans` field is misleading (every book has `AccessViaMusic`).
- **Franchise:** Black Library books carry about 20 series names, so they are grouped by publisher as "Warhammer" (`FRANCHISES` in `Book.kt`).
- **Changing the wishlist** (2027-01-01): `POST /1.0/wishlist` with `{"asin": ...}` gives 201, also when the book is already there.
  `DELETE /1.0/wishlist/<asin>` gives 204, also when it isn't.
- **Series:** `GET /1.0/catalog/products/<series asin>?response_groups=relationships` lists every book. Placeholders for future books are
  dated 2200 and can't be bought. Translations are series of their own. New recordings (Horus Heresy, 2026) are new books in the same series.
- **Publisher:** `GET /1.0/catalog/products?publisher=Black Library`, pages count from **0**, and too high a page repeats the last one.
- **Library:** `GET /1.0/library`, up to 1000 per page, pages count from **1**. About 4 MB for 550 books. Plus books are in it too.
- **Recommendations:** `/1.0/recommendations` is gone (404). `catalog/products/<asin>/sims` works.
- **Sign-in:** follows `mkb79/Audible`. The app has its own device registration. Don't copy another tool's login into it.
- **Sign-out** must keep `deregister_all_existing_accounts` false, or it signs out every Audible device.
- **Tests:** `app/src/test/resources/wishlist.json` has the shape of a real reply with made-up books. Keep real
  wishlists, names and tokens out of the tests.
- **Try the background check over adb:** `adb shell cmd jobscheduler run -f -n androidx.work.systemjobscheduler app.audiblewishlist <job id>`
  (id from `adb shell dumpsys jobscheduler app.audiblewishlist`). WorkManager skips it when it isn't due yet; "Check now" runs the same code.
- **Try a new book in a followed series:** install the debug build over the app (same key, keeps the data), take the book's ID out of `known` in
  `no_backup/shelf.json` with `run-as`, and tap "Check now". That changes the real wishlist, so undo it after.
- **Build:** needs `JAVA_HOME` set to a JDK 21.
