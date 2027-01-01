package app.audiblewishlist

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory

class MainActivity : ComponentActivity() {
    private val model: AppModel by viewModels { viewModelFactory { initializer { AppModel(application) } } }
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        if (savedInstanceState == null) take(intent)
        setContent { Wishlist(model, ::openBook) { notifications.launch(Manifest.permission.POST_NOTIFICATIONS) } }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); take(intent) }
    override fun onStart() { super.onStart(); model.shown() }
    override fun onStop() { super.onStop(); model.samples.stop() }

    private fun take(intent: Intent) {
        if (!intent.getBooleanExtra(SHOW_NEWS, false)) return
        model.page = Page.List
        model.opened = null
        model.query = ""
        model.show = Show.News
    }

    /** Opens the book in Audible's app, or the browser without it. */
    private fun openBook(asin: String) {
        val link = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.audible.com/pd/$asin"))
        try {
            startActivity(Intent(link).setPackage("com.audible.application"))
        } catch (error: ActivityNotFoundException) {
            try { startActivity(link) } catch (error: ActivityNotFoundException) { }
        }
    }
}
