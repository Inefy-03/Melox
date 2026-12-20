package com.melox.player.ui.component

import android.content.Context
import android.widget.Toast
import androidx.annotation.StringRes

private val toastSentenceBreak = Regex("。|(?<!\\.)\\.(?=\\s|$)")

internal fun showToast(context: Context, message: CharSequence, duration: Int) {
    val text = toastSentenceBreak.replace(message) { match ->
        if (message.substring(match.range.last + 1).isBlank()) "" else "\n"
    }.replace(Regex("\\n[ \\t]+"), "\n")
    Toast.makeText(context, text, duration).show()
}

internal fun showToast(context: Context, @StringRes message: Int, duration: Int) {
    showToast(context, context.getString(message), duration)
}
