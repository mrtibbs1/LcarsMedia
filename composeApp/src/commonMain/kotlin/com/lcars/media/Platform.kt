package com.lcars.media

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.lcars.media.model.MediaItem
import com.lcars.media.model.PlaylistEntry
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
    val canManageFolders: Boolean get() = false
    fun folders(): List<String> = emptyList()
    suspend fun pickAndAddFolder(): Boolean = false
    fun removeFolder(path: String) {}
}

/** Streams media bytes in and out, used by Wi-Fi/USB transfer and podcast downloads. */
interface MediaFiles {
    suspend fun copyTo(item: MediaItem, out: ByteWriteChannel, onProgress: (Long) -> Unit = {})
    suspend fun save(entry: PlaylistEntry, input: ByteReadChannel, onProgress: (Long) -> Unit = {}): MediaItem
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

    @Composable
    fun VideoSurface(modifier: Modifier)
}
