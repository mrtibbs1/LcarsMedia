package com.lcars.media

import android.app.Application
import android.graphics.Color
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.PlayerView
import com.lcars.media.sync.SYNC_PORT
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface

class AndroidPlatform(private val app: Application) : Platform {
    override val deviceName: String =
        Settings.Global.getString(app.contentResolver, "device_name")?.takeIf { it.isNotBlank() }
            ?: "${Build.MANUFACTURER} ${Build.MODEL}"
    override val platformName = "Android"
    override val appVersion = "1.0.0"
    override val serverPort = SYNC_PORT

    /** Received files and podcast downloads live here (no extra storage permission needed). */
    val mediaRoot: File = File(app.getExternalFilesDir(null) ?: app.filesDir, "LCARS")

    override val storage: TextStorage = object : TextStorage {
        override suspend fun read(name: String): String? = withContext(Dispatchers.IO) {
            File(app.filesDir, name).takeIf { it.exists() }?.readText()
        }

        override suspend fun write(name: String, text: String) {
            withContext(Dispatchers.IO) {
                val target = File(app.filesDir, name)
                val tmp = File(app.filesDir, "$name.tmp")
                tmp.writeText(text)
                if (!tmp.renameTo(target)) {
                    target.writeText(text)
                    tmp.delete()
                }
            }
        }
    }

    override val library: MediaLibrary = AndroidLibrary(app, mediaRoot)
    override val mediaFiles: MediaFiles = AndroidMediaFiles(app, mediaRoot)
    override val player = AndroidPlayer(app)
    override val discovery: DeviceDiscovery = AndroidDiscovery(app)
    override val usb: UsbBridge? = null
    override val usbHelp =
        "To use a cable: connect this phone to your PC, turn on USB debugging (Settings › Developer options), " +
            "then press CONNECT ANDROID VIA USB in the Windows app and accept the prompt on this phone."

    override fun localAddresses(): List<String> = lanAddresses()

    @Composable
    override fun VideoSurface(modifier: Modifier) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = this@AndroidPlatform.player.exo
                    useController = false
                    setShutterBackgroundColor(Color.BLACK)
                    setBackgroundColor(Color.BLACK)
                }
            },
            modifier = modifier,
            onRelease = { it.player = null },
        )
    }
}

internal fun lanAddresses(): List<String> = try {
    NetworkInterface.getNetworkInterfaces().toList()
        .filter { it.isUp && !it.isLoopback }
        .flatMap { it.inetAddresses.toList() }
        .filterIsInstance<Inet4Address>()
        .mapNotNull { it.hostAddress }
} catch (e: Exception) {
    emptyList()
}
