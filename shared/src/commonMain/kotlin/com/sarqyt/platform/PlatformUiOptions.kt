package com.sarqyt.platform

import androidx.compose.ui.text.input.PlatformImeOptions

/**
 * Настройки клавиатуры для поля одноразового кода.
 *
 * На iOS — `textContentType = .oneTimeCode`: клавиатура сама предлагает
 * код из пришедшего письма (Почта) или СМС одним нажатием. На Android
 * ничего не нужно — null.
 */
internal expect fun oneTimeCodeImeOptions(): PlatformImeOptions?

/**
 * Диалог во весь экран, включая статус-бар и полоску «домой»: для
 * просмотра фото на чёрном фоне без светлых полей по краям.
 */
internal expect fun fullScreenDialogProperties(): androidx.compose.ui.window.DialogProperties
