package kr.ac.cau.hamstermind.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri

/**
 * Hands [url] to whatever app on the device opens links, and reports whether
 * one did.
 *
 * Two screens send a link out — a card's original Instagram post (#49) and the
 * artist's account on the credits screen (#58) — and both have to survive a
 * device with no browser installed at all. That is not a hypothetical: a bare
 * emulator image is exactly that, and an emulator is exactly what the
 * presentation runs on. So the guard lives here once; a second copy is a
 * second place to forget the `try`, and what it would hide is a crash in front
 * of the class.
 *
 * It returns false rather than throwing, so the caller can say so on screen,
 * and it never decides what that message is.
 */
fun openExternalLink(context: Context, url: String): Boolean = try {
    context.startActivity(
        Intent(Intent.ACTION_VIEW, url.toUri())
            // The activity is started from a composable's context, which is
            // not guaranteed to be an Activity in every host.
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
    true
} catch (_: ActivityNotFoundException) {
    false
}
