package com.sarqyt

import androidx.compose.ui.window.ComposeUIViewController
import com.sarqyt.ui.AppConfig
import com.sarqyt.ui.SarqytRoot
import com.sarqyt.partner.PartnerRoot
import platform.Foundation.NSBundle
import platform.UIKit.UIViewController

/**
 * Точка входа для Swift: возвращает контроллер, внутри которого живёт весь общий UI.
 * Вызывается из `ContentView.swift`.
 */
fun MainViewController(): UIViewController {
    // Ключи лежат в Info.plist, чтобы iOS-сборка настраивалась так же,
    // как Android — через BuildConfig, и адреса не попадали в исходники.
    // На симуляторе хост-машина доступна как localhost.
    AppConfig.apiBaseUrl =
        NSBundle.mainBundle.objectForInfoDictionaryKey("ApiBaseUrl") as? String
            ?: "http://localhost:8080"
    AppConfig.kaspiPayUrl =
        NSBundle.mainBundle.objectForInfoDictionaryKey("KaspiPayUrl") as? String ?: ""

    return ComposeUIViewController { SarqytRoot() }
}

/** Отдельная точка входа для приложения Sarqyt Partner. */
fun PartnerMainViewController(demoPage: Int = -1): UIViewController {
    AppConfig.apiBaseUrl =
        NSBundle.mainBundle.objectForInfoDictionaryKey("ApiBaseUrl") as? String
            ?: "https://api.sarqytapp.com"
    return ComposeUIViewController { PartnerRoot(demoPage = demoPage) }
}
