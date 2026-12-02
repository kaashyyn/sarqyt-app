package com.sarqyt.platform

import androidx.compose.ui.text.input.PlatformImeOptions

internal actual fun oneTimeCodeImeOptions(): PlatformImeOptions? = null

internal actual fun fullScreenDialogProperties(): androidx.compose.ui.window.DialogProperties =
    androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
