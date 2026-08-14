package com.sarqyt.platform

import androidx.compose.foundation.Image
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.CoreGraphics.CGAffineTransformMakeScale
import platform.CoreImage.CIContext
import platform.CoreImage.CIFilter
import platform.CoreImage.createCGImage
// Класс-методы Objective-C приезжают в Kotlin как расширения метакласса,
// поэтому импортируются отдельно от самого CIFilter.
import platform.CoreImage.filterWithName
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.dataUsingEncoding
import platform.UIKit.UIImage
import platform.UIKit.UIImagePNGRepresentation
import platform.posix.memcpy

@Composable
actual fun QrCodeImage(payload: String, modifier: Modifier) {
    val bitmap = remember(payload) { encodeQr(payload) }

    if (bitmap == null) {
        // Кодирование не должно ломать экран билета — человекочитаемый код рядом всё равно работает.
        Icon(
            Icons.Default.QrCode2,
            contentDescription = "QR недоступен",
            tint = Color(0xFF94A3B8),
            modifier = modifier
        )
        return
    }

    Image(
        bitmap = bitmap,
        contentDescription = "QR-код заказа",
        modifier = modifier,
        // Без сглаживания: размытые границы модулей сканеры читают заметно хуже.
        filterQuality = FilterQuality.None
    )
}

@OptIn(ExperimentalForeignApi::class)
private fun encodeQr(payload: String): ImageBitmap? {
    @Suppress("CAST_NEVER_SUCCEEDS")
    val message = (payload as NSString).dataUsingEncoding(NSUTF8StringEncoding) ?: return null

    val filter = CIFilter.filterWithName(
        "CIQRCodeGenerator",
        withInputParameters = mapOf(
            "inputMessage" to message,
            // "M" — тот же уровень коррекции, что и у Android-реализации на zxing.
            "inputCorrectionLevel" to "M"
        )
    ) ?: return null

    // CIQRCodeGenerator отдаёт картинку размером в модулях (~25×25 px);
    // без увеличения она превратится в мыло при растягивании на весь билет.
    val generated = filter.outputImage ?: return null
    val scaled = generated.imageByApplyingTransform(CGAffineTransformMakeScale(12.0, 12.0))

    val cgImage = CIContext.context().createCGImage(scaled, fromRect = scaled.extent) ?: return null
    val png = UIImagePNGRepresentation(UIImage.imageWithCGImage(cgImage)) ?: return null

    return org.jetbrains.skia.Image.makeFromEncoded(png.toByteArray()).toComposeImageBitmap()
}

@OptIn(ExperimentalForeignApi::class)
private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    val bytes = ByteArray(size)
    if (size > 0) {
        bytes.usePinned { memcpy(it.addressOf(0), this.bytes, this.length) }
    }
    return bytes
}
