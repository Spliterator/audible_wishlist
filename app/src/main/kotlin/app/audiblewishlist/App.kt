package app.audiblewishlist

import android.app.Application
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient

open class App : Application() {
    protected open val http by lazy { OkHttpClient.Builder().callTimeout(60, TimeUnit.SECONDS).build() }
    val audible by lazy { Audible(http, noBackupFilesDir) }
    val shelf by lazy { Saved(File(noBackupFilesDir, "shelf.json"), Shelf.serializer(), Shelf()) }
    private val checking = Mutex()

    /** Reads the wishlist again and returns what's worth telling. */
    suspend fun check(): List<Alert> = checking.withLock {
        val fresh = audible.wishlist()
        // The wishlist matters more, so without an answer the last known credit price stays.
        val credit = try { audible.creditPrice() } catch (error: IOException) { shelf.value.planCredit }
        var alerts = emptyList<Alert>()
        shelf.update { old -> old.copy(planCredit = credit).take(fresh, LocalDate.now(), System.currentTimeMillis()).also { alerts = it.second }.first }
        alerts
    }
}
