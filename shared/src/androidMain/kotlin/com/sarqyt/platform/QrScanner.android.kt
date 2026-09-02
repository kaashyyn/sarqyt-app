package com.sarqyt.platform

import androidx.activity.ComponentActivity
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

private var scanLauncher: (() -> Unit)? = null
private var scanResult: ((String) -> Unit)? = null
private var scanError: ((String) -> Unit)? = null

/**
 * Регистрация сканера. Вызывается из активити один раз при создании:
 * `registerForActivityResult` позже этого момента Android запрещает.
 *
 * Тот же приём, что и у выбора фотографии рядом: общий код зовёт
 * функцию без контекста, а активити заранее оставляет ему пусковой крючок.
 */
fun initSarqytQrScanner(activity: ComponentActivity) {
    val launcher = activity.registerForActivityResult(ScanContract()) { result ->
        val contents = result.contents
        // contents == null — человек закрыл экран кнопкой «назад».
        // Это не ошибка, и сообщать о ней нечего.
        if (contents != null) scanResult?.invoke(contents)
    }
    scanLauncher = {
        launcher.launch(
            ScanOptions()
                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                .setPrompt("Наведите камеру на QR заведения")
                .setBeepEnabled(false)
                .setOrientationLocked(false),
        )
    }
}

actual fun scanQrCode(onResult: (String) -> Unit, onError: (String) -> Unit) {
    scanResult = onResult
    scanError = onError
    scanLauncher?.invoke() ?: onError("Сканер пока недоступен")
}

actual fun qrScannerAvailable(): Boolean = scanLauncher != null
