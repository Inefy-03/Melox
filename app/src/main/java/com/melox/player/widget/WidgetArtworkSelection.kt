package com.melox.player.widget

/** Keeps a ready cover visible until its replacement completes, including an absent cover. */
internal class WidgetArtworkSelection<K : Any, T : Any> {
    class Request<K>(val key: K)

    private var request: Request<K>? = null
    val key: K? get() = request?.key

    var loading = false
        private set
    var visible: T? = null
        private set

    fun select(key: K?): Request<K>? {
        if (this.key == key) return null
        request = key?.let(::Request)
        loading = request != null
        if (key == null) visible = null
        return request
    }

    fun complete(request: Request<K>, artwork: T?): Boolean {
        if (this.request !== request || !loading) return false
        loading = false
        visible = artwork
        return true
    }
}
