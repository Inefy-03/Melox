package com.melox.player.playback

import android.content.Context
import android.media.AudioTrack
import java.lang.ref.WeakReference
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import java.nio.ByteBuffer
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.metadata.MetadataOutput
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.video.VideoRendererEventListener

internal object PlaybackOutput {
    val current = MutableStateFlow<WeakReference<AudioTrack>?>(null)
    val refreshes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
}

@UnstableApi
internal class PrecisionRenderersFactory(
    context: Context,
    private val highPrecisionEnabled: Boolean,
    private val replayGainMultiplier: () -> Float,
    private val equalizerGains: () -> List<Float>,
    private val stemMixer: TransitionStemMixer,
    private val isActiveDeck: () -> Boolean,
    private val onFloatOutputChanged: (Boolean) -> Unit,
) : DefaultRenderersFactory(context) {
    override fun buildVideoRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        eventHandler: Handler,
        eventListener: VideoRendererEventListener,
        allowedVideoJoiningTimeMs: Long,
        out: ArrayList<Renderer>,
    ) = Unit

    override fun buildTextRenderers(
        context: Context,
        output: TextOutput,
        outputLooper: Looper,
        extensionRendererMode: Int,
        out: ArrayList<Renderer>,
    ) = Unit

    override fun buildCameraMotionRenderers(
        context: Context,
        extensionRendererMode: Int,
        out: ArrayList<Renderer>,
    ) = Unit

    override fun buildImageRenderers(context: Context, out: ArrayList<Renderer>) = Unit

    override fun createSecondaryRenderer(
        renderer: Renderer,
        eventHandler: Handler,
        videoRendererEventListener: VideoRendererEventListener,
        audioRendererEventListener: AudioRendererEventListener,
        textRendererOutput: TextOutput,
        metadataRendererOutput: MetadataOutput,
    ): Renderer? = null

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioOutputPlaybackParams: Boolean,
    ): AudioSink {
        val clock = SpectrumClock(isActiveDeck)
        var output: WeakReference<AudioTrack>? = null
        return object : ForwardingAudioSink(
            DefaultAudioSink.Builder(context)
                .setAudioTrackProvider { config, attributes, sessionId, trackContext ->
                    DefaultAudioSink.AudioTrackProvider.DEFAULT
                        .getAudioTrack(config, attributes, sessionId, trackContext)
                        .also { output = WeakReference(it) }
                }
                .setAudioProcessorChain(
                    PcmPlaybackProcessorChain(
                        equalizerGains = equalizerGains,
                        stemMixer = stemMixer,
                        spectrumClock = clock,
                        gain = replayGainMultiplier,
                    ),
                )
                .setEnableFloatOutput(highPrecisionEnabled)
                .setEnableAudioOutputPlaybackParameters(false)
                .build(),
        ) {
            private var pending: ByteBuffer? = null

            override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
                if (pending !== buffer) {
                    pending = buffer
                    clock.beginBuffer(presentationTimeUs)
                }
                val handled = super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
                if (handled) pending = null
                return handled
            }

            override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
                val position = super.getCurrentPositionUs(sourceEnded)
                if (position != AudioSink.CURRENT_POSITION_NOT_SET) {
                    clock.positionUs = position
                    if (isActiveDeck() && PlaybackOutput.current.value !== output) {
                        PlaybackOutput.current.value = output
                    }
                }
                return position
            }

            override fun play() {
                super.play()
                if (isActiveDeck()) PlaybackOutput.refreshes.tryEmit(Unit)
            }

            override fun pause() {
                super.pause()
                if (isActiveDeck()) PlaybackOutput.refreshes.tryEmit(Unit)
            }

            override fun flush() {
                PlaybackOutput.current.compareAndSet(output, null)
                pending = null
                clock.positionUs = Long.MIN_VALUE
                super.flush()
            }

            override fun release() {
                PlaybackOutput.current.compareAndSet(output, null)
                super.release()
            }

            override fun setListener(listener: AudioSink.Listener) {
                super.setListener(object : AudioSink.Listener by listener {
                    override fun onAudioTrackInitialized(config: AudioSink.AudioTrackConfig) {
                        listener.onAudioTrackInitialized(config)
                        onFloatOutputChanged(highPrecisionEnabled && config.encoding == C.ENCODING_PCM_FLOAT)
                    }

                })
            }
        }
    }
}
