package app.starlingmap

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.app.NotificationCompat
import org.json.JSONObject

// "Już idę", "Jestem OK", "Zadzwoń" under a message or a question (R4-4). The
// page knows who the notice was about; this hands over the choice and its tag.
// Same unlock rule as the check-in on the sharing notification: an answer in
// the person's name is never sent from a locked phone.
object QuickReply {
    private val CHOICES = listOf("omw" to R.string.quick_omw, "ok" to R.string.quick_ok, "call" to R.string.quick_call)
    private const val EXTRA_WHICH = "which"
    private const val EXTRA_TAG = "tag"

    fun fits(tag: String) = tag == "chat" || tag.startsWith("ask-")

    fun addTo(ctx: Context, n: NotificationCompat.Builder, tag: String) {
        CHOICES.forEachIndexed { i, (which, label) ->
            val code = (tag.hashCode() and 0xFFFFFF) * 4 + i
            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            val tap = if (Build.VERSION.SDK_INT >= 31) {
                PendingIntent.getBroadcast(ctx, code, fill(Intent(ctx, QuickReplyReceiver::class.java), which, tag), flags)
            } else {
                PendingIntent.getActivity(ctx, code, fill(Intent(ctx, QuickReplyActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), which, tag), flags)
            }
            n.addAction(NotificationCompat.Action.Builder(0, ctx.getString(label), tap).setAuthenticationRequired(true).build())
        }
    }

    private fun fill(i: Intent, which: String, tag: String) = i.putExtra(EXTRA_WHICH, which).putExtra(EXTRA_TAG, tag)

    fun send(ctx: Context, intent: Intent) {
        val which = intent.getStringExtra(EXTRA_WHICH) ?: return
        val tag = intent.getStringExtra(EXTRA_TAG) ?: return
        // The notice is older than the page: nobody knows any more who it was from.
        if (!PageHost.alive()) return result(ctx, false)
        PageHost.evalAwake("globalThis.__bliskoQuick && __bliskoQuick(${JSONObject.quote(which)}, ${JSONObject.quote(tag)})")
    }

    fun result(ctx: Context, sent: Boolean) {
        val app = ctx.applicationContext
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(app, if (sent) R.string.quick_sent else R.string.quick_failed, Toast.LENGTH_SHORT).show()
        }
    }
}

class QuickReplyReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) = QuickReply.send(ctx, intent)
}

// Below Android 12, where only an activity makes a locked phone ask for the unlock.
class QuickReplyActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        QuickReply.send(this, intent)
        finish()
    }
}
