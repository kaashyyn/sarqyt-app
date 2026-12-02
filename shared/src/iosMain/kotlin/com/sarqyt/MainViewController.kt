@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.runtime.ExperimentalComposeApi::class)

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
            ?: ""
    AppConfig.kaspiPayUrl =
        NSBundle.mainBundle.objectForInfoDictionaryKey("KaspiPayUrl") as? String ?: ""
    // Client ID iOS-клиента Google — из настроек сборки, как адрес API.
    AppConfig.googleClientId =
        (NSBundle.mainBundle.objectForInfoDictionaryKey("GoogleClientId") as? String)
            ?.takeUnless { it.startsWith("$(") }.orEmpty()
    // Версию берём из бандла, а не из константы в коде: в Xcode её задаёт
    // MARKETING_VERSION таргета, и вторая копия номера рано или поздно
    // разъехалась бы с той, что уехала в App Store.
    AppConfig.appVersion =
        NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: ""

    AppConfig.osVersion = platform.UIKit.UIDevice.currentDevice.systemVersion
    // Дерево доступности Compose с 1.8 строит сам, когда его запрашивает
    // VoiceOver или XCTest, — отдельная настройка для UI-тестов больше не нужна.
    return ComposeUIViewController { SarqytRoot() }
}

/** Отдельная точка входа для приложения Sarqyt Partner. */
fun PartnerMainViewController(demoPage: Int = -1): UIViewController {
    AppConfig.apiBaseUrl =
        NSBundle.mainBundle.objectForInfoDictionaryKey("ApiBaseUrl") as? String
            ?: ""
    AppConfig.appVersion =
        NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: ""
    AppConfig.osVersion = platform.UIKit.UIDevice.currentDevice.systemVersion
    return ComposeUIViewController { PartnerRoot(demoPage = demoPage) }
}
