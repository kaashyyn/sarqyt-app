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
        setContent { PartnerRoot(demoPage = intent.getIntExtra("screenshot_page", -1)) }
    }
}
