package com.sarqyt.partner.android

import androidx.activity.compose.setContent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.sarqyt.api.SavedPosition
import com.sarqyt.partner.PartnerLanguage
import com.sarqyt.partner.PartnerRoot
import com.sarqyt.partner.PartnerViewModel
import com.sarqyt.ui.AppConfig
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Runs on a real Compose screen with a local preview account, never a live venue. */
@RunWith(AndroidJUnit4::class)
class SavedPositionUiTest {
    @Test fun selectSavedItemEnterQuantityPublishAndKeepHistoryAfterDeletingTemplate() {
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val originalUrl = AppConfig.apiBaseUrl
        val scenario = ActivityScenario.launch(PartnerActivity::class.java)
        lateinit var vm: PartnerViewModel
        try {
            scenario.onActivity { activity ->
                AppConfig.apiBaseUrl = "http://127.0.0.1:9"
                vm = PartnerViewModel(initialToken = null, preview = true)
                vm.language(PartnerLanguage.RU)
                vm.savePosition(SavedPosition("ui-cinnabon", "Синабон", photoUrl = "https://example.invalid/test.jpg",
                    price = 2000, oldPrice = 3500, from = "19:00", to = "23:00"))
                activity.setContent { PartnerRoot(vm = vm) }
            }
            assertNotNull(device.wait(Until.findObject(By.text("Позиции")), 15_000))
            device.findObject(By.text("Позиции")).click()
            assertNotNull(device.wait(Until.findObject(By.text("Синабон")), 5_000))
            val before = vm.state.value.dashboard!!.listings.size
            device.findObject(By.text("Выставить")).click()
            val input = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 5_000)
            assertNotNull(input)
            input.text = "0"
            device.waitForIdle()
            device.findObjects(By.text("Выставить")).last().click()
            device.waitForIdle()
            assertEquals("Zero quantity must not publish", before, vm.state.value.dashboard!!.listings.size)
            assertNotNull(device.findObject(By.clazz("android.widget.EditText")))
            input.text = "4"
            device.waitForIdle()
            device.findObjects(By.text("Выставить")).last().click()
            device.wait(Until.gone(By.clazz("android.widget.EditText")), 5_000)
            assertEquals(before + 1, vm.state.value.dashboard!!.listings.size)
            val published = vm.state.value.dashboard!!.listings.last()
            assertEquals("Синабон", published.title)
            assertEquals(4, published.bagsTotal)
            assertEquals(2000, published.price)
            device.findObject(By.text("Удалить")).click()
            assertNotNull(device.wait(Until.findObject(By.text("Удалить из каталога?")), 3_000))
            device.findObjects(By.text("Удалить")).last().click()
            device.wait(Until.gone(By.text("Удалить из каталога?")), 3_000)
            assertTrue(vm.state.value.dashboard!!.positions.isEmpty())
            device.findObject(By.text("История")).click()
            assertNotNull(device.wait(Until.findObject(By.text("Синабон")), 5_000))
            assertEquals(4, vm.state.value.publicationHistory!!.entries.first { it.listing.id == published.id }.listing.bagsTotal)
            assertTrue(vm.state.value.demo)
        } finally {
            scenario.close()
            AppConfig.apiBaseUrl = originalUrl
        }
    }
}
