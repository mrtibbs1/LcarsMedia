package com.lcars.media

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState
import com.lcars.media.sync.SYNC_PORT
import com.lcars.media.ui.theme.Lcars
import com.lcars.media.ui.theme.lcarsStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

class DesktopPlatform : Platform {
    private val home = File(System.getProperty("user.home"))

    /** App settings: %APPDATA%\LCARSMedia */
    val dataDir: File = File(System.getenv("APPDATA") ?: home.absolutePath, "LCARSMedia").apply { mkdirs() }

    /** Files received from the phone and podcast downloads: %USERPROFILE%\LCARS Media\<KIND> */
    val mediaRoot: File = File(home, "LCARS Media").apply { mkdirs() }

    override val deviceName: String = System.getenv("COMPUTERNAME")
        ?: runCatching { InetAddress.getLocalHost().hostName }.getOrDefault("Windows PC")
    override val platformName = "Windows"
    override val appVersion = "1.3.0"
    override val serverPort = SYNC_PORT

    override val storage: TextStorage = object : TextStorage {
        override suspend fun read(name: String): String? = withContext(Dispatchers.IO) {
            File(dataDir, name).takeIf { it.exists() }?.readText()
        }

        override suspend fun write(name: String, text: String) {
            withContext(Dispatchers.IO) {
                val target = File(dataDir, name)
                val tmp = File(dataDir, "$name.tmp")
                tmp.writeText(text)
                if (!tmp.renameTo(target)) {
                    target.writeText(text)
                    tmp.delete()
                }
            }
        }
    }

    override val library: MediaLibrary = DesktopLibrary(dataDir, mediaRoot)
    override val mediaFiles: MediaFiles = DesktopMediaFiles(mediaRoot)
    override val player = VlcPlayer()
    override val discovery: DeviceDiscovery = DesktopDiscovery()
    override val usb: UsbBridge = AdbUsbBridge()
    override val usbHelp =
        "Needs Android platform-tools (adb). On the phone turn on USB debugging (Settings › Developer options), " +
            "plug in the cable, press CONNECT ANDROID VIA USB and accept the prompt on the phone. " +
            "The phone app opens automatically."

    override fun localAddresses(): List<String> = lanAddresses()

    /** Set by Main so full-screen video can resize the window. */
    var windowState: WindowState? = null

    override fun setFullscreen(on: Boolean) {
        windowState?.placement = if (on) WindowPlacement.Fullscreen else WindowPlacement.Floating
    }

    @Composable
    override fun VideoSurface(modifier: Modifier) {
        val frame by player.frame.collectAsState()
        Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
            val image = frame
            if (image != null) {
                Image(image, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            } else {
                Text("AWAITING VIDEO SIGNAL", style = lcarsStyle(16.sp, Lcars.Gray))
            }
        }
    }
}

private val VIRTUAL_ADAPTER = Regex("(?i)virtual|vmware|vbox|hyper-v|vethernet|loopback|bluetooth|tap-|wsl|docker")

internal fun lanAddresses(): List<String> = try {
    NetworkInterface.getNetworkInterfaces().toList()
        .filter { it.isUp && !it.isLoopback && !VIRTUAL_ADAPTER.containsMatchIn(it.displayName ?: "") }
        .flatMap { it.inetAddresses.toList() }
        .filterIsInstance<Inet4Address>()
        .filter { it.isSiteLocalAddress }
        .mapNotNull { it.hostAddress }
} catch (e: Exception) {
    emptyList()
}
