package com.sarqyt.android

import android.app.Application
import com.sarqyt.platform.initSarqytPlatform
import com.sarqyt.ui.AppConfig

class SarqytApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Общий код обращается к файлам и Intent'ам через Context — отдаём его
        // до того, как ViewModel полезет в хранилище.
        initSarqytPlatform(this)
        com.sarqyt.push.initFirebasePush(this)
        AppConfig.apiBaseUrl = BuildConfig.API_BASE_URL
        AppConfig.kaspiPayUrl = BuildConfig.KASPI_PAY_URL
        AppConfig.googleClientId = BuildConfig.GOOGLE_WEB_CLIENT_ID
        AppConfig.appVersion = BuildConfig.VERSION_NAME
    }
}
