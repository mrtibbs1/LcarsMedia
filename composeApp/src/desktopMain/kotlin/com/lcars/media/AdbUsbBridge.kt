package com.lcars.media

import com.lcars.media.sync.RemoteDevice
import com.lcars.media.sync.SYNC_PORT
import com.lcars.media.sync.USB_LOCAL_PORT
import com.lcars.media.sync.Via
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * USB link: uses Android's adb to forward a local PC port to the phone's sync server, then the normal
 * sync protocol runs over the cable. Works without Wi-Fi and is usually faster for large transfers.
 */
class AdbUsbBridge : UsbBridge {

    override suspend fun connect(): RemoteDevice = withContext(Dispatchers.IO) {
        val adb = findAdb() ?: error(
            "adb not found. Install Android SDK platform-tools and add it to PATH, " +
                "or unzip it into a 'platform-tools' folder next to LCARSMedia.exe",
        )
        run(adb, "start-server")
        val listing = run(adb, "devices")
        val lines = listing.lines().drop(1).map { it.trim() }.filter { it.isNotEmpty() }
        val ready = lines.firstOrNull { it.split(Regex("\\s+")).getOrNull(1) == "device" }
        if (ready == null) {
            when {
                lines.any { it.contains("unauthorized") } ->
                    error("Phone not authorized. Unlock the phone and accept 'Allow USB debugging', then try again.")
                lines.any { it.contains("offline") } ->
                    error("Phone is offline. Unplug and reconnect the cable.")
                else ->
                    error("No Android device on USB. Connect the cable and enable USB debugging in Developer options.")
            }
        }
        val serial = ready.split(Regex("\\s+")).first()

        // Open LCARS Media on the phone so its sync server is running.
        run(adb, "-s", serial, "shell", "am", "start", "-n", "com.lcars.media/com.lcars.media.MainActivity")
        run(adb, "-s", serial, "forward", "tcp:$USB_LOCAL_PORT", "tcp:$SYNC_PORT")
        val model = run(adb, "-s", serial, "shell", "getprop", "ro.product.model").trim().ifBlank { serial }
        delay(1_500)
        RemoteDevice("$model (USB)", "127.0.0.1", USB_LOCAL_PORT, Via.USB)
    }

    private fun run(vararg command: String): String {
        val process = ProcessBuilder(*command).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        if (!process.waitFor(30, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            error("adb timed out")
        }
        return output
    }

    private fun findAdb(): String? {
        val exe = if (System.getProperty("os.name").lowercase().contains("win")) "adb.exe" else "adb"
        val candidates = mutableListOf<File>()
        System.getProperty("jpackage.app-path")?.let { File(it).parentFile?.let { dir -> candidates += File(dir, "platform-tools/$exe") } }
        candidates += File(System.getProperty("user.dir"), "platform-tools/$exe")
        listOf("ANDROID_HOME", "ANDROID_SDK_ROOT").forEach { key ->
            System.getenv(key)?.let { candidates += File(it, "platform-tools/$exe") }
        }
        System.getenv("LOCALAPPDATA")?.let { candidates += File(it, "Android/Sdk/platform-tools/$exe") }
        candidates += File(System.getProperty("user.home"), "platform-tools/$exe")
        candidates += File("C:/platform-tools/$exe")
        System.getenv("PATH")?.split(File.pathSeparator)?.forEach { candidates += File(it, exe) }
        return candidates.firstOrNull { it.isFile }?.absolutePath
    }
}
