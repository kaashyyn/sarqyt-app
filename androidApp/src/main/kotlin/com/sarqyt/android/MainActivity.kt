package com.sarqyt.android

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.sarqyt.referral.Referrals
import com.sarqyt.ui.SarqytRoot
import com.sarqyt.platform.AndroidBiometricHost
import com.sarqyt.platform.initLocationPermission
import com.sarqyt.platform.initNotificationPermission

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
        // Ссылку, которой приложение запустили, забираем до первого кадра:
        // код блогера должен лежать в Referrals раньше, чем ViewModel
        // на него подпишется.
        handleLink(intent)
        AndroidBiometricHost.bind(this)
        // Регистрация launcher'ов разрешений возможна только до STARTED,
        // поэтому она здесь, а не в момент, когда разрешение понадобится.
        initLocationPermission(this)
        initNotificationPermission(this)
        enableEdgeToEdge()
        setContent {
            SarqytRoot(onRestoringChange = { restoring = it })
        }
    }

    /**
     * Ссылка пришла в уже запущенное приложение.
     *
     * Activity объявлена без singleTask, поэтому система обычно создаёт
     * её заново, но не всегда — на переход из свёрнутого состояния
     * прилетает именно onNewIntent, и без этого код блогера терялся бы
     * ровно у тех, кто открыл ссылку вторым касанием.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLink(intent)
    }

    private fun handleLink(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        intent.data?.toString()?.let(Referrals::handleLink)
    }
}
