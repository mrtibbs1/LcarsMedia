package com.lcars.media

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.lcars.media.ui.App
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.awt.Dimension
import javax.swing.UIManager

fun main() {
    // Native-looking folder picker on Windows.
    runCatching { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) }

    val platform = DesktopPlatform()
    val controller = AppController(platform, CoroutineScope(SupervisorJob() + Dispatchers.Main))
    controller.start()

    application {
        val windowState = rememberWindowState(width = 1280.dp, height = 820.dp)
        platform.windowState = windowState
        Window(
            onCloseRequest = {
                controller.stop()
                platform.player.release()
                exitApplication()
            },
            title = "LCARS Media",
            state = windowState,
        ) {
            window.minimumSize = Dimension(820, 560)
            window.background = java.awt.Color.BLACK
            App(controller)
        }
    }
}
