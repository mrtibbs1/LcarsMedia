package com.lcars.media.ui

import androidx.compose.runtime.Composable

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    // Windows has no system Back button: the builder closes with Cancel or Save.
}
