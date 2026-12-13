package com.melox.player.ui.component.library

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex

/** Leaves one decode slot available to the current player while lists load artwork. */
internal class ArtworkDecodeLimiter {
    private val lock = Any()
    private val waiting = ArrayDeque<Request>()
    private val writeHandoff = Mutex()
    private var running = 0
    private var backgroundRunning = 0

    inner class Request internal constructor(
        internal var foreground: Boolean,
        internal var prefetch: Boolean,
    ) {
        internal val ready = CompletableDeferred<Unit>()
        internal var submitted = false
        internal var started = false
        internal var countsAsBackground = false
        private var visibleConsumers = 0

        fun attachVisible() = synchronized(lock) {
            visibleConsumers++
            if (!foreground && prefetch) {
                prefetch = false
                startWaitingRequests()
            }
        }

        fun detachVisible() = synchronized(lock) {
            visibleConsumers--
            if (visibleConsumers == 0 && !foreground && !started) prefetch = true
        }

        fun promote(foreground: Boolean = true) = synchronized(lock) {
            if (this.foreground || (!foreground && !prefetch)) return@synchronized
            this.foreground = foreground
            prefetch = false
            startWaitingRequests()
        }
    }

    fun request(foreground: Boolean, prefetch: Boolean = false): Request =
        Request(foreground, prefetch && !foreground)

    /** Release one slot early. Further writes stay inline so a slow disk cannot queue bitmaps. */
    suspend fun <T : Any> decodeAndWrite(
        request: Request,
        load: () -> T?,
        write: suspend (T) -> Unit,
    ) {
        val result = decode(request) {
            val loaded = load() ?: return@decode null
            if (writeHandoff.tryLock()) loaded else {
                write(loaded)
                null
            }
        } ?: return
        try {
            write(result)
        } finally {
            writeHandoff.unlock()
        }
    }

    suspend fun <T> decode(foreground: Boolean, block: suspend () -> T): T =
        decode(request(foreground), block)

    suspend fun <T> decode(request: Request, block: suspend () -> T): T {
        synchronized(lock) {
            check(!request.submitted)
            request.submitted = true
            waiting.addLast(request)
            startWaitingRequests()
        }
        try {
            request.ready.await()
            return block()
        } finally {
            synchronized(lock) {
                if (request.started) {
                    running--
                    if (request.countsAsBackground) backgroundRunning--
                } else {
                    waiting.remove(request)
                }
                startWaitingRequests()
            }
        }
    }

    /** Called only while holding [lock]; promotion never restarts an active decode. */
    private fun startWaitingRequests() {
        while (running < 3) {
            val next = waiting.firstOrNull { it.foreground }
                ?: if (backgroundRunning < 2) {
                    waiting.firstOrNull { !it.prefetch } ?: waiting.firstOrNull()
                } else null
            next ?: return
            waiting.remove(next)
            next.started = true
            next.countsAsBackground = !next.foreground
            running++
            if (next.countsAsBackground) backgroundRunning++
            next.ready.complete(Unit)
        }
    }
}
