package com.sarqyt.partner.android

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Opt-in, local-only workload. gfxinfo records all app windows, including dialogs. */
@RunWith(AndroidJUnit4::class)
class PartnerFrameBenchmark {
    @Test fun catalogueHistoryTabsAndPublishDialog() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("frameBenchmark") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val device = UiDevice.getInstance(instrumentation)
        val context = instrumentation.targetContext
        val originalUrl = AppConfig.apiBaseUrl
        val scenario = ActivityScenario.launch(PartnerActivity::class.java)
        val results = File(context.getExternalFilesDir(null), "frame-benchmark").apply { mkdirs() }
        lateinit var vm: PartnerViewModel
        try {
            val photos = (1..12).map { index ->
                val photo = File(context.cacheDir, "frame-photo-$index.jpg")
                val bitmap = Bitmap.createBitmap(960, 720, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.drawColor(Color.rgb(170 + index * 4, 110 + index * 5, 65 + index * 3))
                val paint = Paint().apply { color = Color.WHITE; textSize = 90f }
                canvas.drawText("Cinnabon $index", 50f, 360f, paint)
                photo.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                bitmap.recycle()
                photo.toURI().toString()
            }
            scenario.onActivity { activity ->
                AppConfig.apiBaseUrl = "http://127.0.0.1:9"
                vm = PartnerViewModel(initialToken = null, preview = true)
                vm.language(PartnerLanguage.RU)
                repeat(60) { index ->
                    val position = SavedPosition("perf-$index", "Синабон ${index + 1}", photoUrl = photos[index % photos.size],
                        price = 2000, oldPrice = 3500, from = "19:00", to = "23:00")
                    vm.savePosition(position)
                    vm.publishPosition(position, 5)
                }
                activity.setContent { PartnerRoot(vm = vm) }
            }
            fun click(text: String) {
                repeat(3) { attempt ->
                    device.waitForIdle()
                    try {
                        val node = device.wait(Until.findObject(By.text(text)), 5_000)
                        assertNotNull("Missing control: $text", node)
                        if (text == "Выставить" || text == "Отмена") {
                            fun activate(current: android.view.accessibility.AccessibilityNodeInfo): Boolean {
                                if (current.text?.toString() == text) {
                                    var action: android.view.accessibility.AccessibilityNodeInfo? = current
                                    while (action != null && !action.isClickable) action = action.parent
                                    if (action != null && action.isEnabled && action.performAction(
                                            android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)) return true
                                }
                                for (index in 0 until current.childCount) {
                                    val child = current.getChild(index) ?: continue
                                    if (activate(child)) return true
                                }
                                return false
                            }
                            val roots = instrumentation.uiAutomation.windows.mapNotNull { it.root }
                            assertTrue("Activate $text", roots.any { activate(it) })
                        } else node.click()
                        device.waitForIdle()
                        return
                    } catch (stale: androidx.test.uiautomator.StaleObjectException) {
                        if (attempt == 2) throw stale
                    }
                }
            }
            fun scroll(up: Boolean) {
                val x = device.displayWidth / 2
                val top = device.displayHeight * 32 / 100
                val bottom = device.displayHeight * 80 / 100
                assertTrue(device.swipe(x, if (up) bottom else top, x, if (up) top else bottom, 36))
            }
            fun measure(name: String, block: () -> Unit) {
                device.waitForIdle()
                device.executeShellCommand("dumpsys gfxinfo ${context.packageName} reset")
                block()
                device.waitForIdle()
                val dump = device.executeShellCommand("dumpsys gfxinfo ${context.packageName} framestats")
                File(results, "$name.txt").writeText(dump)
                instrumentation.sendStatus(0, Bundle().apply { putString("stream", "FRAME_BENCHMARK $name saved\n") })
            }
            assertNotNull(device.wait(Until.findObject(By.text("Позиции")), 15_000))
            click("Позиции")
            if (InstrumentationRegistry.getArguments().getString("framePhase") != "interactions") {
            // Warm image decoding, layout and compiled paths before collecting steady-state runs.
            repeat(3) { scroll(true) }
            repeat(3) { scroll(false) }
            repeat(3) { run ->
                measure("catalogue-${run + 1}") {
                    repeat(10) { scroll(true) }
                    repeat(10) { scroll(false) }
                }
            }
            // Re-entering the screen resets its scroll position.
            click("Сегодня"); click("Позиции")
            click("История")
            repeat(2) { scroll(true) }; repeat(2) { scroll(false) }
            repeat(3) { run ->
                measure("history-${run + 1}") {
                    repeat(10) { scroll(true) }
                    repeat(10) { scroll(false) }
                }
            }
            click("Сегодня"); click("Позиции")
            }
            measure("tabs") {
                repeat(8) { click("История"); click("Выставлено"); click("Каталог") }
            }
            // The first card action can be below the fold on a phone-sized display.
            for (attempt in 0 until 6) {
                val action = device.wait(Until.findObject(By.text("Выставить")), 2_000)
                if (action != null && action.visibleBounds.bottom <= device.displayHeight * 78 / 100) break
                device.swipe(device.displayWidth / 2, device.displayHeight * 70 / 100,
                    device.displayWidth / 2, device.displayHeight * 55 / 100, 20)
                device.waitForIdle()
            }
            assertNotNull("Catalogue publish action", device.wait(Until.findObject(By.text("Выставить")), 5_000))
            measure("publish-dialog") {
                repeat(8) {
                    click("Выставить")
                    assertNotNull(device.wait(Until.findObject(By.clazz("android.widget.EditText")), 5_000))
                    click("Отмена")
                    assertTrue(device.wait(Until.gone(By.clazz("android.widget.EditText")), 5_000))
                    assertTrue(device.wait(Until.gone(By.text("Отмена")), 5_000))
                }
            }
            File(results, "device.txt").writeText(
                "Package: ${context.packageName}\n" +
                    "Build: ${android.os.Build.FINGERPRINT}\n" +
                    "Debuggable: ${(context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0}\n" +
                    "60 saved items, 62 history rows, 12 local JPEGs (960x720); no network or live account.\n" +
                    device.executeShellCommand("dumpsys display")
            )
        } catch (failure: Throwable) {
            device.dumpWindowHierarchy(File(results, "failure.xml"))
            device.takeScreenshot(File(results, "failure.png"))
            throw failure
        } finally {
            // Gradle may uninstall the test package; keep diagnostic artifacts on shared storage.
            val suffix = InstrumentationRegistry.getArguments().getString("resultsTag", "")
                .filter { it.isLetterOrDigit() || it == '-' }
            val destination = "/sdcard/Download/sarqyt-partner-frames" + if (suffix.isEmpty()) "" else "-$suffix"
            device.executeShellCommand("mkdir -p $destination")
            device.executeShellCommand("cp -R ${results.absolutePath}/. $destination/")
            scenario.close()
            AppConfig.apiBaseUrl = originalUrl
        }
    }
}
