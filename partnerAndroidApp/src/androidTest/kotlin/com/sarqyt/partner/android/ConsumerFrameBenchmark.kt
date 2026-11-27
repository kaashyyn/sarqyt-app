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
import com.sarqyt.model.Category
import com.sarqyt.model.Listing
import com.sarqyt.platform.GeoPoint
import com.sarqyt.ui.screen.SearchMode
import com.sarqyt.ui.screen.SearchScreen
import com.sarqyt.ui.screen.VenueScreen
import com.sarqyt.ui.theme.SarqytTheme
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Consumer Compose screens in the existing benchmark host; local fixtures, no live API. */
@RunWith(AndroidJUnit4::class)
class ConsumerFrameBenchmark {
    @Test fun photoFeedAndVenueMapLink() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("frameBenchmark") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val device = UiDevice.getInstance(instrumentation)
        val results = File(context.getExternalFilesDir(null), "consumer-frame-benchmark").apply { mkdirs() }
        val scenario = ActivityScenario.launch(PartnerActivity::class.java)
        try {
            val photos = (1..12).map { index ->
                val photo = File(context.cacheDir, "consumer-frame-photo-$index.jpg")
                val bitmap = Bitmap.createBitmap(960, 720, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.drawColor(Color.rgb(170 + index * 4, 110 + index * 5, 65 + index * 3))
                canvas.drawText("Cafe $index", 50f, 360f, Paint().apply { color = Color.WHITE; textSize = 90f })
                photo.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                bitmap.recycle()
                photo.toURI().toString()
            }
            val origin = GeoPoint(43.2389, 76.8897)
            val listings = (1..60).map { index ->
                Listing(id = index, merchantId = "local-$index", name = "Кафе $index", category = Category.CAFE,
                    lat = 43.2469, lng = 76.8897, bagsLeft = 5, price = 2000, oldPrice = 3500,
                    pickupTime = "19:00–23:00", address = "Улица Щепкина, 1", description = "Свежая выпечка",
                    imageUrl = photos[(index - 1) % photos.size])
            }
            scenario.onActivity { activity ->
                activity.setContent {
                    SarqytTheme(darkTheme = false) {
                        SearchScreen(query = "", onQueryChange = {}, listings = listings, venueImages = emptyMap(),
                            origin = origin, hasLocation = true, mode = SearchMode.ALL, onModeChange = {},
                            filtersActive = false, onOpenFilters = {}, onOpenSort = {}, sortLabel = "Сортировка",
                            autoFocus = false, onListingClick = {}, onVenueClick = {}, onClose = {})
                    }
                }
            }
            assertNotNull(device.wait(Until.findObject(By.text("Рекомендуем для вас")), 15_000))
            fun scroll(up: Boolean) {
                val x = device.displayWidth / 2
                val top = device.displayHeight * 32 / 100
                val bottom = device.displayHeight * 80 / 100
                assertTrue(device.swipe(x, if (up) bottom else top, x, if (up) top else bottom, 36))
            }
            repeat(3) { scroll(true) }; repeat(3) { scroll(false) }
            repeat(3) { run ->
                device.waitForIdle()
                device.executeShellCommand("dumpsys gfxinfo ${context.packageName} reset")
                repeat(10) { scroll(true) }; repeat(10) { scroll(false) }
                device.waitForIdle()
                File(results, "consumer-feed-${run + 1}.txt").writeText(
                    device.executeShellCommand("dumpsys gfxinfo ${context.packageName} framestats"))
                instrumentation.sendStatus(0, Bundle().apply { putString("stream", "Consumer feed run ${run + 1} saved\n") })
            }
            scenario.onActivity { activity ->
                activity.setContent {
                    SarqytTheme(darkTheme = false) {
                        VenueScreen(venue = listings.first().copy(name = "Délice", bagsLeft = 0), listings = emptyList(),
                            origin = origin, reviews = null, reviewsLoading = false, isFavourite = false,
                            isAlerted = true, onBack = {}, onListingClick = {}, onToggleFavourite = {},
                            onAlertToggle = {}, onReportReview = {})
                    }
                }
            }
            assertNotNull(device.wait(Until.findObject(By.text("Посмотреть в 2ГИС")), 5_000))
            device.waitForIdle()
            device.takeScreenshot(File(results, "venue-2gis.png"))
            File(results, "device.txt").writeText("${android.os.Build.FINGERPRINT}\n" +
                "60 consumer listings, 12 local JPEGs (960x720), warmed cache; no network.\n")
        } finally {
            device.executeShellCommand("mkdir -p /sdcard/Download/sarqyt-consumer-frames-oct06")
            device.executeShellCommand("cp -R ${results.absolutePath}/. /sdcard/Download/sarqyt-consumer-frames-oct06/")
            scenario.close()
        }
    }
}
