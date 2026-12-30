package app.infiniflow.dictation.share

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.content.IntentCompat
import app.infiniflow.dictation.Dictation
import app.infiniflow.dictation.R
import app.infiniflow.dictation.Settings
import app.infiniflow.dictation.audio.AudioDecode
import app.infiniflow.dictation.widget.DictateWidget

/**
 * Share sheet entry. Shared text gets the usual cleanup; a shared audio file is transcribed.
 * The result is copied to the clipboard. There is no screen: it finishes as soon as the work is done.
 */
class ShareActivity : Activity() {

    private val main = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Dictation reads settings, and this may be the first thing to start the app in this process.
        Settings.init(this)

        val incoming: Intent? = intent
        if (incoming == null || incoming.action != Intent.ACTION_SEND) {
            finish()
            return
        }
        val type = incoming.type.orEmpty()
        val text = if (type == "text/plain") incoming.getStringExtra(Intent.EXTRA_TEXT) else null
        val audio: Uri? = if (type.startsWith("audio/")) {
            IntentCompat.getParcelableExtra(incoming, Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            null
        }
        if (text == null && audio == null) {
            toast(R.string.share_error)
            finish()
            return
        }

        val app = applicationContext
        val style = Dictation.styleFor(null)
        val copiedMessage = if (text != null) R.string.share_copied_text else R.string.share_copied_audio
        Thread {
            val result = runCatching {
                when {
                    text != null -> Dictation.finish(app, text, FloatArray(0), style).cleaned
                    audio != null -> Dictation.process(app, AudioDecode.decode(app, audio), style).cleaned
                    else -> error("Nothing to share")
                }
            }
            main.post { deliver(result, copiedMessage) }
        }.start()
    }

    /** Runs on the main thread: copies the text, says what happened, and closes the activity. */
    private fun deliver(result: Result<String>, copiedMessage: Int) {
        val cleaned = result.getOrNull()
        when {
            cleaned == null -> toast(R.string.share_error)
            cleaned.isBlank() -> toast(R.string.share_empty)
            else -> {
                getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("InfiniFlow", cleaned))
                toast(copiedMessage)
                DictateWidget.refresh(this)
            }
        }
        finish()
    }

    private fun toast(message: Int) {
        Toast.makeText(this, getString(message), Toast.LENGTH_SHORT).show()
    }
}
