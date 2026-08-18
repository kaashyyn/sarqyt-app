package com.sarqyt.server

import com.sarqyt.server.service.ImageType
import com.sarqyt.server.service.MediaService
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Загрузка фотографий.
 *
 * Главное здесь — что тип определяется по содержимому. Имя файла и
 * `Content-Type` пишет клиент, а раздаём мы: `evil.jpg` с HTML внутри
 * стал бы страницей на нашем домене.
 */
class MediaServiceTest {

    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()) + ByteArray(20)
    private val png = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    ) + ByteArray(20)
    private val webp = "RIFF".toByteArray() + ByteArray(4) + "WEBP".toByteArray() + ByteArray(20)

    @Test
    fun `формат берётся из первых байтов`() {
        assertEquals(ImageType.JPEG, ImageType.of(jpeg))
        assertEquals(ImageType.PNG, ImageType.of(png))
        assertEquals(ImageType.WEBP, ImageType.of(webp))
    }

    @Test
    fun `html не картинка, даже если назвать его jpg`() {
        assertNull(ImageType.of("<svg onload=alert(1)>".toByteArray()))
        assertNull(ImageType.of("<!doctype html><script>".toByteArray()))
        assertNull(ImageType.of(ByteArray(4)))
    }

    @Test
    fun `картинка ложится на диск, адрес абсолютный`() {
        val dir = Files.createTempDirectory("media-test")
        val url = MediaService(config(dir.toString())).save(jpeg)

        assertTrue(url.startsWith("https://sarqytapp.com/api/v1/media/"), url)
        val name = url.substringAfterLast('/')
        assertTrue(name.endsWith(".jpg"), name)
        assertTrue(Files.exists(dir.resolve(name)), "файла нет на диске")
        // Хвостов от записи не остаётся: временный файл переименован, а не скопирован.
        assertEquals(1, Files.list(dir).use { it.count() }.toInt())
    }

    @Test
    fun `чужой формат отклоняется до записи`() {
        val dir = Files.createTempDirectory("media-test")
        val e = assertFailsWith<ApiException> { MediaService(config(dir.toString())).save("нет".toByteArray()) }

        assertEquals(400, e.status)
        assertEquals(0, Files.list(dir).use { it.count() }.toInt())
    }

    @Test
    fun `слишком большое фото отклоняется`() {
        val dir = Files.createTempDirectory("media-test")
        val big = jpeg + ByteArray(MediaService.MAX_BYTES)
        val e = assertFailsWith<ApiException> { MediaService(config(dir.toString())).save(big) }

        assertEquals(413, e.status)
        assertEquals(0, Files.list(dir).use { it.count() }.toInt())
    }

    private fun config(dir: String): Config = Config.fromEnv { key ->
        when (key) {
            "DATABASE_URL" -> "jdbc:h2:mem:media;MODE=PostgreSQL"
            "MEDIA_DIR" -> dir
            "PUBLIC_SITE_URL" -> "https://sarqytapp.com"
            else -> null
        }
    }
}
