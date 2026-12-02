package com.sarqyt.platform

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.text.input.PlatformImeOptions
import platform.UIKit.UITextContentTypeOneTimeCode

@OptIn(ExperimentalComposeUiApi::class)
internal actual fun oneTimeCodeImeOptions(): PlatformImeOptions? =
    PlatformImeOptions { textContentType(UITextContentTypeOneTimeCode) }

@OptIn(ExperimentalComposeUiApi::class)
internal actual fun fullScreenDialogProperties(): androidx.compose.ui.window.DialogProperties =
    androidx.compose.ui.window.DialogProperties(
        usePlatformDefaultWidth = false,
        usePlatformInsets = false,
        scrimColor = androidx.compose.ui.graphics.Color.Black,
    )
