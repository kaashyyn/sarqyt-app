package com.sarqyt.partner.android

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

/** Критический UI smoke: приложение стартует, логотип/CTA видны и язык меняется. */
@RunWith(AndroidJUnit4::class)
class PartnerSmokeTest {
    @Test
    fun loginScreenIsUsableAndChangesLanguage() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val device = UiDevice.getInstance(instrumentation)
        context.startActivity(
            context.packageManager.getLaunchIntentForPackage(context.packageName)!!
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK),
        )

        assertNotNull(device.wait(Until.findObject(By.text("Sarqyt Partner")), 8_000))
        assertNotNull(device.findObject(By.text("RU")))
        device.findObject(By.text("EN")).click()
        assertNotNull(device.wait(Until.findObject(By.text("Work email")), 3_000))
        assertNotNull(device.findObject(By.text("Get code")))
    }
}
