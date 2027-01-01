package app.audiblewishlist

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.IOException

/** Plays one book's sample at a time, straight from Audible. */
class SamplePlayer(private val context: Context, private val failed: () -> Unit) {
    data class Now(val asin: String, val loading: Boolean)

    var now by mutableStateOf<Now?>(null); private set
    private var player: MediaPlayer? = null
    private val audio = context.getSystemService(AudioManager::class.java)
    private val speech = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(speech)
        .setWillPauseWhenDucked(true).setOnAudioFocusChangeListener { if (it < 0) stop() }.build()
    /** Headphones pulled out: don't go on over the speaker. */
    private val unplugged = object : BroadcastReceiver() { override fun onReceive(context: Context, intent: Intent) = stop() }

    fun toggle(book: Book) {
        val same = now?.asin == book.asin
        stop()
        if (!same && book.sample != null) play(book.asin, book.sample)
    }

    private fun play(asin: String, address: String) {
        now = Now(asin, loading = true)
        context.registerReceiver(unplugged, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), Context.RECEIVER_NOT_EXPORTED)
        val player = MediaPlayer().also { this.player = it }
        player.setAudioAttributes(speech)
        player.setOnPreparedListener {
            if (audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { it.start(); now = Now(asin, loading = false) } else stop()
        }
        player.setOnCompletionListener { stop() }
        player.setOnErrorListener { _, _, _ -> stop(); failed(); true }
        try {
            player.setDataSource(address)
            player.prepareAsync()
        } catch (error: IOException) {
            stop(); failed()
        }
    }

    fun stop() {
        val old = player ?: return
        player = null
        now = null
        old.release()
        audio.abandonAudioFocusRequest(focus)
        context.unregisterReceiver(unplugged)
    }
}
