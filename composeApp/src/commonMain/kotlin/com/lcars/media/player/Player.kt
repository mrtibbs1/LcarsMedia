package com.lcars.media.player

import com.lcars.media.data.PositionStore
import com.lcars.media.model.MediaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class PlayerState(
    val current: MediaItem? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val speed: Float = 1f,
    val queue: List<MediaItem> = emptyList(),
    val index: Int = 0,
    val error: String? = null,
    val shuffle: Boolean = false,
    val repeat: Boolean = false,
    val volume: Int = 100,
)

/** Implemented with Media3 ExoPlayer on Android and VLC (vlcj) on Windows. */
interface PlayerController {
    val state: StateFlow<PlayerState>
    fun setQueue(items: List<MediaItem>, startIndex: Int, startPositionMs: Long)
    fun play()
    fun pause()
    fun next()
    fun previous()
    fun playAt(index: Int)
    fun seekTo(positionMs: Long)
    fun setSpeed(speed: Float)
    fun setShuffle(on: Boolean)
    fun setRepeat(on: Boolean)
    /** 0–100 */
    fun setVolume(percent: Int)
    fun release()
}

/** Adds resume points for podcasts and audiobooks on top of the platform player. */
class PlaybackCoordinator(
    private val player: PlayerController,
    private val positions: PositionStore,
    scope: CoroutineScope,
    private val onNearlyFinished: (MediaItem) -> Unit = {},
) {
    val state: StateFlow<PlayerState> = player.state

    init {
        scope.launch {
            player.state.collect { s ->
                val cur = s.current ?: return@collect
                if (cur.kind.isSpoken) {
                    positions.record(cur.key, s.positionMs, s.durationMs)
                    if (s.durationMs > 0 && s.positionMs > s.durationMs - 20_000) onNearlyFinished(cur)
                }
            }
        }
    }

    fun playList(items: List<MediaItem>, startIndex: Int = 0) {
        if (items.isEmpty()) return
        val i = startIndex.coerceIn(items.indices)
        val item = items[i]
        val resume = if (item.kind.isSpoken) positions.resumePoint(item.key) else 0L
        player.setQueue(items, i, resume)
    }

    fun toggle() = if (state.value.isPlaying) player.pause() else player.play()
    fun next() = player.next()
    fun previous() = player.previous()
    fun playAt(index: Int) = player.playAt(index)
    fun seekTo(ms: Long) = player.seekTo(ms)
    fun setSpeed(speed: Float) = player.setSpeed(speed)
    fun toggleShuffle() = player.setShuffle(!state.value.shuffle)
    fun toggleRepeat() = player.setRepeat(!state.value.repeat)
    fun setVolume(percent: Int) = player.setVolume(percent.coerceIn(0, 100))

    fun skip(deltaMs: Long) {
        val s = state.value
        val max = if (s.durationMs > 0) s.durationMs else Long.MAX_VALUE
        player.seekTo((s.positionMs + deltaMs).coerceIn(0, max))
    }
}
