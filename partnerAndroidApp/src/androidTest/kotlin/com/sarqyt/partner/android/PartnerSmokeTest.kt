package com.sarqyt.partner.android

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** Критический UI smoke: приложение стартует, логотип/CTA видны и язык меняется. */
@RunWith(AndroidJUnit4::class)
class PartnerSmokeTest {
    @Test
    fun welcomeExplainsTheServiceAndOpensLogin() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val device = UiDevice.getInstance(instrumentation)
        context.startActivity(
            context.packageManager.getLaunchIntentForPackage(context.packageName)!!
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK),
        )

        // A signed-out launch explains the service and does not create a demo venue.
        assertNotNull(device.wait(Until.findObject(By.text(java.util.regex.Pattern.compile("Хорошая еда.*|Good food.*|Жақсы тағам.*"))), 20_000))
        assertNull(device.findObject(By.text("Демонстрационное заведение")))
        if (device.findObject(By.text("EN")) == null) {
            device.swipe(device.displayWidth / 2, device.displayHeight * 4 / 5,
                device.displayWidth / 2, device.displayHeight / 5, 30)
        }
        assertNotNull(device.wait(Until.findObject(By.text("EN")), 3_000))
        device.findObject(By.text("EN")).click()
        assertNotNull(device.wait(Until.findObject(By.text("Join as a partner")), 3_000))
        device.findObject(By.text("Sign in")).click()
        assertNotNull(device.wait(Until.findObject(By.text("Dashboard sign in")), 3_000))
    }
}
