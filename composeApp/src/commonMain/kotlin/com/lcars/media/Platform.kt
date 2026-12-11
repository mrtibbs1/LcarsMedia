package com.lcars.media

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.lcars.media.model.MediaItem
import com.lcars.media.model.PlaylistEntry
import com.lcars.media.model.PodcastSettings
import com.lcars.media.player.PlayerController
import com.lcars.media.sync.RemoteDevice
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.ByteWriteChannel
import kotlinx.coroutines.flow.StateFlow

/** Small text files (JSON) in the app's private data folder. */
interface TextStorage {
    suspend fun read(name: String): String?
    suspend fun write(name: String, text: String)
}

/** Finds the media on this device. */
interface MediaLibrary {
    suspend fun scan(): List<MediaItem>

    /** Every folder seen by the last [scan] ("Music/Jazz"), including ones with no media in them. */
    fun scannedFolders(): List<String> = emptyList()
    val canManageFolders: Boolean get() = false
    fun folders(): List<String> = emptyList()
    suspend fun pickAndAddFolder(): Boolean = false
    fun removeFolder(path: String) {}
}

/** Streams media bytes in and out, used by Wi-Fi/USB transfer and podcast downloads. */
interface MediaFiles {
    suspend fun copyTo(item: MediaItem, out: ByteWriteChannel, onProgress: (Long) -> Unit = {})
    suspend fun save(entry: PlaylistEntry, input: ByteReadChannel, onProgress: (Long) -> Unit = {}): MediaItem

    /** Deletes a file LCARS Media downloaded or received. Never touches the user's own media folders. */
    suspend fun delete(item: MediaItem): Boolean
}

/** Finds other LCARS Media apps on the local network (mDNS / DNS-SD). */
interface DeviceDiscovery {
    val devices: StateFlow<List<RemoteDevice>>
    fun start(name: String, port: Int)
    fun stop()
}

/** Opens a link to a phone over a USB cable (Windows side only). */
interface UsbBridge {
    suspend fun connect(): RemoteDevice
}

/** Everything that differs between Android and Windows. */
interface Platform {
    val deviceName: String
    val platformName: String
    val appVersion: String
    val serverPort: Int
    val storage: TextStorage
    val library: MediaLibrary
    val mediaFiles: MediaFiles
    val player: PlayerController
    val discovery: DeviceDiscovery
    val usb: UsbBridge?
    val usbHelp: String
    fun localAddresses(): List<String>

    /** Android: background checks with WorkManager. Windows: checks run while the app is open. */
    fun schedulePodcastUpdates(settings: PodcastSettings) {}

    /** True on phones and tablets: drags start with a long press so lists can still scroll. */
    val isTouch: Boolean get() = false

    /** Full-screen video: Windows fills the screen, Android hides the status and navigation bars. */
    fun setFullscreen(on: Boolean) {}

    /** False on mobile data, so "Wi-Fi only" can skip automatic downloads. */
    fun isUnmeteredNetwork(): Boolean = true

    @Composable
    fun VideoSurface(modifier: Modifier)
}
