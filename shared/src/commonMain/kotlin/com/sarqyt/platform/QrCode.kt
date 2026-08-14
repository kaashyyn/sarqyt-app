package com.sarqyt.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * QR-код заказа. Реализации разные, потому что общего кодировщика нет:
 * Android использует zxing, iOS — CIQRCodeGenerator из CoreImage.
 * Payload и уровень коррекции у обеих реализаций одинаковые, поэтому
 * билет сканируется одинаково на любой платформе.
 */
@Composable
expect fun QrCodeImage(payload: String, modifier: Modifier)
