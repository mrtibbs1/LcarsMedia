package com.lcars.media.ui

import androidx.compose.runtime.Composable

/** Android's Back button / gesture closes the current overlay; on Windows there is nothing to do. */
@Composable
expect fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit)
