package tv.aura.bard

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import tv.aura.link.Link

/** What the overlay should do when it opens: answer the phone, or announce [news]. Held here so no other app can hand one in. */
object FromPhone {
    var question: String? = null
    var news: String? = null
}

/**
 * Opens aurajarvis:// links, which the phone app sends through the TV's remote service. Any app could send
 * one, so a new phone is only accepted by pressing OK here, and a question only if sealed with its key.
 */
class LinkActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val link = intent.data
        when (link?.host) {
            "pair" -> {
                val host = link.getQueryParameter("host").orEmpty()
                val key = link.getQueryParameter("key").orEmpty()
                // A home network address and a whole key, or nothing.
                if (host.matches(Regex("(192\\.168|10\\.\\d+|172\\.(1[6-9]|2\\d|3[01]))\\.\\d+\\.\\d+")) &&
                    key.matches(Regex("[0-9a-f]{64}"))
                ) confirm(host, key) else finish()
            }
            "ask", "tell" -> {
                val way = if (link.host == "ask") Link.ASK else Link.TELL
                val key = phoneKey(this)
                val sealed = runCatching { Link.unhex(link.getQueryParameter("m").orEmpty()) }.getOrNull()
                val words = if (key != null && sealed != null) Link.open(key, way, sealed) else null
                if (words != null && way == Link.TELL) {
                    // Cancelled in the phone's notification shade.
                    val at = words.substringBefore('\n').toLongOrNull()
                    if (at != null) alarms(this).remove(at, words.substringAfter('\n'))
                } else if (words != null) {
                    FromPhone.question = words
                    startActivity(Intent(this, OverlayActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                finish()
            }
            else -> finish()
        }
    }

    private fun confirm(host: String, key: String) {
        AlertDialog.Builder(this)
            .setTitle("Connect a phone to Jarvis?")
            .setMessage("The phone at $host will be able to receive what you send it, and Jarvis will be able " +
                "to ring it and show its notifications here. Accept only if you just tapped Connect.")
            .setPositiveButton("Connect") { _, _ -> rememberPhone(this, host, key); finish() }
            .setNegativeButton("Cancel") { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }
}
