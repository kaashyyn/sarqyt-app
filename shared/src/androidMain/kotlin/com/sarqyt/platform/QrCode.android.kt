package com.sarqyt.platform

import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder

/** Уровень коррекции M: билет показывают с экрана, бликов хватает. */
@Composable
actual fun QrCodeImage(payload: String, modifier: Modifier) {
    val matrix = remember(payload) {
        runCatching {
            Encoder.encode(
                payload,
                ErrorCorrectionLevel.M,
                mapOf(EncodeHintType.CHARACTER_SET to "UTF-8")
            ).matrix
        }.getOrNull()
    }

    if (matrix == null) {
        // Кодирование не должно ломать экран билета — человекочитаемый код ниже всё равно работает.
        Icon(
            Icons.Default.QrCode2,
            contentDescription = "QR недоступен",
            tint = Color(0xFF94A3B8),
            modifier = modifier
        )
        return
    }

    Canvas(modifier = modifier) {
        val quietZone = 2 // модули отступа: без него сканеры теряют код
        val modules = matrix.width + quietZone * 2
        val cell = size.minDimension / modules
        // Центрируем сетку в доступном квадрате
        val originX = (size.width - cell * modules) / 2 + cell * quietZone
        val originY = (size.height - cell * modules) / 2 + cell * quietZone

        for (row in 0 until matrix.height) {
            for (col in 0 until matrix.width) {
                if (matrix.get(col, row).toInt() == 1) {
                    drawRect(
                        Color.Black,
                        topLeft = Offset(originX + col * cell, originY + row * cell),
                        // +0.5 закрывает щели от округления при рендере
                        size = Size(cell + 0.5f, cell + 0.5f)
                    )
                }
            }
        }
    }
}
