package com.lcars.media

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.lcars.media.model.MediaItem
import com.lcars.media.player.PlayerController
import com.lcars.media.player.PlayerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt
import androidx.media3.common.MediaItem as ExoItem

/** Media3 ExoPlayer: music, podcasts, audiobooks and video. Must be used on the main thread. */
class AndroidPlayer(private val context: Context) : PlayerController {
    val exo: ExoPlayer = ExoPlayer.Builder(context)
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
            /* handleAudioFocus = */ true,
        )
        .setHandleAudioBecomingNoisy(true)
        .build()

    private val _state = MutableStateFlow(PlayerState())
    override val state: StateFlow<PlayerState> = _state.asStateFlow()

    private var queue: List<MediaItem> = emptyList()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    init {
        exo.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = publish()
        })
        scope.launch {
            while (isActive) {
                if (exo.isPlaying) publish()
                delay(500)
            }
        }
    }

    private fun publish() {
        val idx = exo.currentMediaItemIndex
        val item = queue.getOrNull(idx)
        val dur = exo.duration
        _state.value = PlayerState(
            current = item,
            isPlaying = exo.isPlaying,
            positionMs = exo.currentPosition.coerceAtLeast(0),
            durationMs = if (dur != C.TIME_UNSET && dur > 0) dur else item?.durationMs ?: 0,
            speed = exo.playbackParameters.speed,
            queue = queue,
            index = idx,
            error = exo.playerError?.let { "Playback error: ${it.errorCodeName}" },
            shuffle = exo.shuffleModeEnabled,
            repeat = exo.repeatMode != Player.REPEAT_MODE_OFF,
            volume = (exo.volume * 100).roundToInt(),
        )
    }

    override fun setQueue(items: List<MediaItem>, startIndex: Int, startPositionMs: Long) {
        queue = items
        exo.setMediaItems(items.map { it.toExo() }, startIndex, startPositionMs)
        exo.prepare()
        exo.play()
        // Start the session service so playback continues in the background with a notification.
        runCatching { context.startService(Intent(context, PlaybackService::class.java)) }
        publish()
    }

    override fun play() {
        if (exo.playbackState == Player.STATE_IDLE) exo.prepare()
        if (exo.playbackState == Player.STATE_ENDED) exo.seekTo(exo.currentMediaItemIndex, 0)
        exo.play()
    }

    override fun pause() = exo.pause()
    override fun next() = exo.seekToNextMediaItem()

    override fun previous() {
        if (exo.currentPosition > 3_000) exo.seekTo(0) else exo.seekToPreviousMediaItem()
    }

    override fun playAt(index: Int) {
        if (index in queue.indices) {
            exo.seekTo(index, 0)
            exo.play()
        }
    }

    override fun seekTo(positionMs: Long) = exo.seekTo(positionMs)
    override fun setSpeed(speed: Float) = exo.setPlaybackSpeed(speed)
    override fun setShuffle(on: Boolean) {
        exo.shuffleModeEnabled = on
    }
    override fun setRepeat(on: Boolean) {
        exo.repeatMode = if (on) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
    }
    override fun setVolume(percent: Int) {
        exo.volume = percent.coerceIn(0, 100) / 100f
        publish()
    }
    override fun release() = exo.release()
}

private fun MediaItem.toExo(): ExoItem = ExoItem.Builder()
    .setMediaId(id)
    .setUri(uriOf(location))
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist.ifBlank { null })
            .setAlbumTitle(album.ifBlank { null })
            .build(),
    )
    .build()

internal fun uriOf(location: String): Uri =
    if (location.startsWith("content://") || location.startsWith("http://") || location.startsWith("https://")) {
        Uri.parse(location)
    } else {
        Uri.fromFile(File(location))
    }
