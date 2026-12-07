package com.lcars.media

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.lcars.media.model.MediaItem
import com.lcars.media.player.PlayerController
import com.lcars.media.player.PlayerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import uk.co.caprica.vlcj.factory.MediaPlayerFactory
import uk.co.caprica.vlcj.factory.discovery.NativeDiscovery
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter
import uk.co.caprica.vlcj.player.embedded.EmbeddedMediaPlayer
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.BufferFormat
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.BufferFormatCallbackAdapter
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.RenderCallbackAdapter
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.format.RV32BufferFormat
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Windows playback through VLC (vlcj). Plays every common audio/video format.
 * Video frames are rendered off-screen and drawn by Compose, so video sits inside the LCARS frame.
 * Requires VLC media player 3.x (64-bit) to be installed.
 */
class VlcPlayer : PlayerController {
    private val _state = MutableStateFlow(PlayerState())
    override val state: StateFlow<PlayerState> = _state.asStateFlow()

    private val _frame = MutableStateFlow<ImageBitmap?>(null)
    val frame: StateFlow<ImageBitmap?> = _frame.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var factory: MediaPlayerFactory? = null
    private var player: EmbeddedMediaPlayer? = null
    private var initFailed = false

    private var queue: List<MediaItem> = emptyList()
    private var index = 0
    private var speed = 1f
    private var pendingSeek = 0L
    private var ended = false
    private var error: String? = null
    private var shuffle = false
    private var repeat = false
    private var volume = 100

    @Volatile private var frameW = 0
    @Volatile private var frameH = 0

    init {
        scope.launch {
            while (isActive) {
                delay(500)
                if (player != null) publish()
            }
        }
    }

    private fun ensurePlayer(): EmbeddedMediaPlayer? {
        player?.let { return it }
        if (initFailed) return null
        return try {
            if (!NativeDiscovery().discover()) {
                throw IllegalStateException(
                    "VLC media player (3.x, 64-bit) was not found. Install it from videolan.org, then restart LCARS Media.",
                )
            }
            val f = MediaPlayerFactory("--no-video-title-show", "--quiet")
            val p = f.mediaPlayers().newEmbeddedMediaPlayer()
            p.videoSurface().set(f.videoSurfaces().newVideoSurface(FormatCallback(), FrameRenderer(), true))
            p.events().addMediaPlayerEventListener(object : MediaPlayerEventAdapter() {
                override fun playing(mediaPlayer: MediaPlayer) {
                    scope.launch { onPlaying() }
                }

                override fun paused(mediaPlayer: MediaPlayer) {
                    scope.launch { publish() }
                }

                override fun finished(mediaPlayer: MediaPlayer) {
                    scope.launch {
                        ended = true
                        advance()
                    }
                }

                override fun error(mediaPlayer: MediaPlayer) {
                    scope.launch {
                        error = "Unable to play ${queue.getOrNull(index)?.fileName ?: "file"}"
                        ended = true
                        advance()
                    }
                }
            })
            factory = f
            player = p
            p
        } catch (t: Throwable) {
            initFailed = true
            error = t.message ?: "VLC failed to start"
            publish()
            null
        }
    }

    private fun onPlaying() {
        val p = player ?: return
        ended = false
        if (pendingSeek > 0) {
            p.controls().setTime(pendingSeek)
            pendingSeek = 0
        }
        if (speed != 1f) p.controls().setRate(speed)
        p.audio().setVolume(volume)
        publish()
    }

    private fun startCurrent(positionMs: Long) {
        val item = queue.getOrNull(index) ?: return
        val p = ensurePlayer() ?: return
        error = null
        ended = false
        pendingSeek = positionMs
        _frame.value = null
        if (!p.media().play(item.location)) error = "Unable to open ${item.fileName}"
        publish()
    }

    /** Next index after the current one, honouring shuffle and repeat; null = stop at the end. */
    private fun nextIndex(): Int? = when {
        queue.isEmpty() -> null
        shuffle && queue.size > 1 -> (queue.indices - index).random()
        index < queue.lastIndex -> index + 1
        repeat -> 0
        else -> null
    }

    private fun advance() {
        val n = nextIndex()
        if (n != null) {
            index = n
            startCurrent(0)
        } else {
            publish()
        }
    }

    override fun setQueue(items: List<MediaItem>, startIndex: Int, startPositionMs: Long) {
        queue = items
        index = startIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        startCurrent(startPositionMs)
    }

    override fun play() {
        val p = player
        if (p == null || ended) startCurrent(0) else p.controls().play()
        publish()
    }

    override fun pause() {
        player?.controls()?.setPause(true)
        publish()
    }

    override fun next() {
        val n = nextIndex() ?: return
        index = n
        startCurrent(0)
    }

    override fun previous() {
        val p = player
        when {
            p != null && p.status().time() > 3_000 -> p.controls().setTime(0)
            index > 0 -> {
                index--
                startCurrent(0)
            }
            else -> p?.controls()?.setTime(0)
        }
        publish()
    }

    override fun playAt(index: Int) {
        if (index in queue.indices) {
            this.index = index
            startCurrent(0)
        }
    }

    override fun seekTo(positionMs: Long) {
        player?.controls()?.setTime(positionMs)
        publish()
    }

    override fun setSpeed(speed: Float) {
        this.speed = speed
        player?.controls()?.setRate(speed)
        publish()
    }

    override fun setShuffle(on: Boolean) {
        shuffle = on
        publish()
    }

    override fun setRepeat(on: Boolean) {
        repeat = on
        publish()
    }

    override fun setVolume(percent: Int) {
        volume = percent.coerceIn(0, 100)
        player?.audio()?.setVolume(volume)
        publish()
    }

    override fun release() {
        scope.cancel()
        runCatching { player?.controls()?.stop() }
        runCatching { player?.release() }
        runCatching { factory?.release() }
        player = null
    }

    private fun publish() {
        val p = player
        val item = queue.getOrNull(index)
        val length = p?.status()?.length() ?: 0L
        _state.value = PlayerState(
            current = item,
            isPlaying = p?.status()?.isPlaying == true,
            positionMs = (p?.status()?.time() ?: 0L).coerceAtLeast(0),
            durationMs = if (length > 0) length else item?.durationMs ?: 0,
            speed = speed,
            queue = queue,
            index = index,
            error = error,
            shuffle = shuffle,
            repeat = repeat,
            volume = volume,
        )
    }

    /** Ask VLC for 32-bit BGRA frames, scaled down to at most 1920×1080. */
    private inner class FormatCallback : BufferFormatCallbackAdapter() {
        override fun getBufferFormat(sourceWidth: Int, sourceHeight: Int): BufferFormat {
            val sw = sourceWidth.coerceAtLeast(2)
            val sh = sourceHeight.coerceAtLeast(2)
            val scale = minOf(1.0, MAX_W.toDouble() / sw, MAX_H.toDouble() / sh)
            val w = ((sw * scale).toInt() / 2 * 2).coerceAtLeast(2)
            val h = ((sh * scale).toInt() / 2 * 2).coerceAtLeast(2)
            frameW = w
            frameH = h
            return RV32BufferFormat(w, h)
        }
    }

    /** Copies each decoded frame into a Skia image that Compose draws. */
    private inner class FrameRenderer : RenderCallbackAdapter(IntArray(MAX_W * MAX_H)) {
        override fun onDisplay(mediaPlayer: MediaPlayer, buffer: IntArray) {
            val w = frameW
            val h = frameH
            if (w <= 0 || h <= 0) return
            val n = w * h
            val bytes = ByteArray(n * 4)
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().put(buffer, 0, n)
            val image = Image.makeRaster(ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.OPAQUE), bytes, w * 4)
            _frame.value = image.toComposeImageBitmap()
        }
    }

    private companion object {
        const val MAX_W = 1920
        const val MAX_H = 1080
    }
}
