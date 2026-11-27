package com.sarqyt.partner.android

import android.app.Application
import com.sarqyt.platform.initSarqytPlatform
import com.sarqyt.ui.AppConfig

class PartnerApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        initSarqytPlatform(this)
        com.sarqyt.push.initFirebasePush(this)
        AppConfig.apiBaseUrl = BuildConfig.API_BASE_URL
        AppConfig.appVersion = BuildConfig.VERSION_NAME
    }
}
