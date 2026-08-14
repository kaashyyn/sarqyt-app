package com.sarqyt.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.sarqyt.ui.SarqytRoot

/**
 * Хост общего UI. Вся логика и экраны живут в модуле :shared — здесь остаётся
 * только то, чего на iOS нет: Activity, edge-to-edge и системный splash.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Держим splash на экране, пока не поднимется сохранённая сессия,
        // иначе на долю секунды мелькает экран входа у уже залогиненного пользователя.
        val splash = installSplashScreen()
        var restoring = true
        splash.setKeepOnScreenCondition { restoring }

        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SarqytRoot(onRestoringChange = { restoring = it })
        }
    }
}
