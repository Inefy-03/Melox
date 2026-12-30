package com.melox.player.data.library

import android.net.Uri

// Network access belongs to the update client, including when a controller supplies a URI.
internal fun Uri.isLocalAudioSource(): Boolean = when (scheme) {
    "content", "file", "android.resource", "asset", "rawresource" -> true
    null -> path?.startsWith('/') == true
    else -> false
}
