package app.audiblewishlist

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import kotlinx.coroutines.launch

enum class Page { List, Settings, SignIn }

private const val STALE = 60 * 60 * 1000L

class AppModel(application: Application) : AndroidViewModel(application) {
    private val app = application as App
    val shelf get() = app.shelf.flow
    var signedIn by mutableStateOf(app.audible.signedIn); private set
    var page by mutableStateOf(Page.List)
    var show by mutableStateOf(Show.All)
    var query by mutableStateOf("")
    var opened by mutableStateOf<String?>(null)
    var busy by mutableStateOf(false); private set
    var problem by mutableStateOf<String?>(null); private set
    var signIn: Audible.SignIn? = null; private set

    /** Called each time the app comes to the front. */
    fun shown() {
        signedIn = app.audible.signedIn
        if (!signedIn) return
        CheckWorker.start(app)
        if (System.currentTimeMillis() - (shelf.value.checkedAt ?: 0) > STALE) refresh()
    }

    fun refresh() = work { app.check() }

    fun startSignIn() {
        signIn = Audible.SignIn()
        problem = null
        page = Page.SignIn
    }

    /** Watches where the sign-in page goes. True once it's done with. */
    fun signInAt(address: String): Boolean {
        val attempt = signIn ?: return true
        val code = attempt.codeIn(address) ?: return false
        signIn = null
        page = Page.List
        work {
            app.audible.finish(attempt, code)
            signedIn = true
            CheckWorker.start(app)
            app.check()
        }
        return true
    }

    fun signOut() = work {
        app.audible.signOut()
        CheckWorker.stop(app)
        page = Page.List
    }

    private fun work(what: suspend () -> Unit) {
        if (busy) return
        busy = true
        problem = null
        viewModelScope.launch {
            try {
                what()
            } catch (error: SignInNeeded) {
                problem = error.message
            } catch (error: java.net.UnknownHostException) {
                problem = "No internet connection"
            } catch (error: IOException) {
                problem = error.message ?: "Couldn't reach Audible"
            } finally {
                busy = false
                signedIn = app.audible.signedIn
            }
        }
    }

    /** Tapping the current sort turns it around. */
    fun sortBy(sort: Sort) { app.shelf.update { it.copy(sort = sort, flipped = it.sort == sort && !it.flipped) } }
    fun showStars(stars: Boolean) { app.shelf.update { it.copy(stars = stars) } }
    fun setOwnCredit(price: Int?) { app.shelf.update { it.copy(ownCredit = price) } }
    fun setRules(rules: Rules) { app.shelf.update { it.copy(rules = rules) } }
    fun setTarget(asin: String, price: Int?) {
        app.shelf.update { it.copy(targets = if (price == null) it.targets - asin else it.targets + (asin to price)) }
    }
}
