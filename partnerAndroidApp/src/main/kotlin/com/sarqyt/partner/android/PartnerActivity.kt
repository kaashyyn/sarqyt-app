package com.sarqyt.partner.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.sarqyt.partner.PartnerRoot
import com.sarqyt.platform.initPartnerPhotoPicker

class PartnerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.sarqyt.platform.initNotificationPermission(this)
        initPartnerPhotoPicker(this)
        enableEdgeToEdge()
        // Режим снимков для магазинов — только в debug. Activity экспортирована,
        // и в релизе любое приложение могло открыть кабинет на демо-экране,
        // кнопки которого работают с настоящей сессией (аудит 2026-12-02, D11).
        val demoPage = if (BuildConfig.DEBUG) intent.getIntExtra("screenshot_page", -1) else -1
        setContent { PartnerRoot(demoPage = demoPage) }
    }
}
