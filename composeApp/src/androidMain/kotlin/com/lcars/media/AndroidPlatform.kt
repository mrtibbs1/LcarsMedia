package com.lcars.media

import android.app.Activity
import android.app.Application
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.lang.ref.WeakReference
import android.graphics.Color
import android.net.ConnectivityManager
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.lcars.media.model.PodcastSettings
import java.util.concurrent.TimeUnit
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
    override val isTouch = true
    override val appVersion = "1.3.0"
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

    override fun schedulePodcastUpdates(settings: PodcastSettings) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (settings.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .setRequiresStorageNotLow(true)
            .build()
        val request = PeriodicWorkRequestBuilder<PodcastWorker>(settings.checkEveryHours.coerceAtLeast(1).toLong(), TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        runCatching {
            WorkManager.getInstance(app)
                .enqueueUniquePeriodicWork("lcars-podcasts", ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }

    /** Set by MainActivity so full-screen video can hide the system bars. */
    var activity: WeakReference<Activity>? = null

    override fun setFullscreen(on: Boolean) {
        val window = activity?.get()?.window ?: return
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (on) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun isUnmeteredNetwork(): Boolean {
        val cm = app.getSystemService(ConnectivityManager::class.java) ?: return true
        return !cm.isActiveNetworkMetered
    }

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
