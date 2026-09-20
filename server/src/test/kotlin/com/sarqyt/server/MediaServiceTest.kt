package com.sarqyt.server

import com.sarqyt.server.service.ImageType
import com.sarqyt.server.service.MediaService
import com.sarqyt.server.service.jpegOrientation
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
        val url = MediaService(config(dir.toString())).save(realJpeg())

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

    @Test
    fun `large photos get smaller display copies while original survives`() {
        val source = java.awt.image.BufferedImage(1800, 1200, java.awt.image.BufferedImage.TYPE_INT_RGB)
        val random = java.util.Random(7)
        for (y in 0 until source.height) for (x in 0 until source.width) source.setRGB(x, y, random.nextInt())
        val output = java.io.ByteArrayOutputStream()
        javax.imageio.ImageIO.write(source, "jpeg", output)
        val bytes = output.toByteArray()
        val dir = Files.createTempDirectory("display-photo-test")
        org.jetbrains.exposed.sql.Database.connect("jdbc:h2:mem:display-owner-${System.nanoTime()};DB_CLOSE_DELAY=-1", driver = "org.h2.Driver")
        org.jetbrains.exposed.sql.transactions.transaction {
            org.jetbrains.exposed.sql.SchemaUtils.create(com.sarqyt.server.db.ReviewUploads)
        }
        val service = MediaService(config(dir.toString()))
        val url = service.save(bytes, reviewOwner = "owner")
        val display = MediaService.displayUrl(url)
        assertTrue(display != url)
        val original = dir.resolve(url.substringAfterLast('/'))
        val optimized = dir.resolve(display.substringAfterLast('/'))
        assertEquals(bytes.size.toLong(), Files.size(original))
        assertTrue(Files.size(optimized) < bytes.size / 2)
        val decoded = javax.imageio.ImageIO.read(optimized.toFile())
        assertEquals(1000, decoded.width)
        service.delete(url, "owner")
        assertTrue(!Files.exists(original) && !Files.exists(optimized))
    }

    @Test
    fun `из фото уходят координаты и прочий exif, ориентация остаётся`() {
        val clean = realJpeg()
        val dirty = withMetadata(clean, orientation = 6)
        val dir = Files.createTempDirectory("media-test")

        val url = MediaService(config(dir.toString())).save(dirty)
        val stored = Files.readAllBytes(dir.resolve(url.substringAfterLast('/')))

        val text = String(stored, Charsets.ISO_8859_1)
        for (secret in listOf("GPS-43.2389N-76.8897E", "iPhone of Aigerim", "xmp-secret", "comment-secret", "mpf-secret")) {
            assertTrue(secret !in text, "в файле осталось: $secret")
        }
        assertEquals(6, jpegOrientation(stored), "без ориентации снимок лёг бы на бок")
        assertEquals(40, javax.imageio.ImageIO.read(stored.inputStream()).width, "картинка не должна сломаться")
    }

    @Test
    fun `метаданные вычищаются и из уже загруженных файлов`() {
        val dir = Files.createTempDirectory("media-test")
        val old = dir.resolve("abcdefabcdefabcd.jpg")
        Files.write(old, withMetadata(realJpeg(), orientation = 1))

        MediaService(config(dir.toString()))
        val first = Files.readAllBytes(old)
        assertTrue("GPS-43.2389N-76.8897E" !in String(first, Charsets.ISO_8859_1))

        // Второй запуск ничего не трогает.
        MediaService(config(dir.toString()))
        assertTrue(first.contentEquals(Files.readAllBytes(old)))
    }

    @Test
    fun `png теряет текстовые блоки`() {
        val png = java.io.ByteArrayOutputStream().also {
            javax.imageio.ImageIO.write(java.awt.image.BufferedImage(4, 4, java.awt.image.BufferedImage.TYPE_INT_RGB), "png", it)
        }.toByteArray()
        val chunk = pngChunk("tEXt", "Location\u000043.23,76.88".toByteArray(Charsets.ISO_8859_1))
        val dirty = png.copyOfRange(0, 33) + chunk + png.copyOfRange(33, png.size)
        val dir = Files.createTempDirectory("media-test")

        val url = MediaService(config(dir.toString())).save(dirty)
        val stored = Files.readAllBytes(dir.resolve(url.substringAfterLast('/')))

        assertTrue("43.23,76.88" !in String(stored, Charsets.ISO_8859_1))
        assertEquals(4, javax.imageio.ImageIO.read(stored.inputStream()).width)
    }

    @Test
    fun `картинка-бомба отклоняется по заголовку, не распаковываясь`() {
        // Маленький файл, который объявляет 20000×20000 — 400 Мп, полтора
        // гигабайта в памяти.
        val bomb = realJpeg().also { patchJpegSize(it, 20_000, 20_000) }
        val dir = Files.createTempDirectory("media-test")

        val e = assertFailsWith<ApiException> { MediaService(config(dir.toString())).save(bomb) }

        assertEquals(400, e.status)
        assertEquals(0, Files.list(dir).use { it.count() }.toInt())
    }

    private fun realJpeg(width: Int = 40, height: Int = 30): ByteArray {
        val image = java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_RGB)
        val out = java.io.ByteArrayOutputStream()
        javax.imageio.ImageIO.write(image, "jpeg", out)
        return out.toByteArray()
    }

    /** JPEG, каким его присылает телефон: EXIF с GPS, XMP, комментарий и кадр MPF в хвосте. */
    private fun withMetadata(jpeg: ByteArray, orientation: Int): ByteArray {
        val tiff = byteArrayOf(
            'M'.code.toByte(), 'M'.code.toByte(), 0, 42, 0, 0, 0, 8,
            0, 1,
            0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, orientation.toByte(), 0, 0,
            0, 0, 0, 0,
        ) + "GPS-43.2389N-76.8897E iPhone of Aigerim".toByteArray()
        val exif = segment(0xE1, "Exif\u0000\u0000".toByteArray(Charsets.ISO_8859_1) + tiff)
        val xmp = segment(0xE1, "http://ns.adobe.com/xap/1.0/\u0000xmp-secret".toByteArray(Charsets.ISO_8859_1))
        val comment = segment(0xFE, "comment-secret".toByteArray())
        val trailer = byteArrayOf(0xFF.toByte(), 0xD8.toByte()) + segment(0xE1, "Exif\u0000\u0000mpf-secret".toByteArray(Charsets.ISO_8859_1)) +
            byteArrayOf(0xFF.toByte(), 0xD9.toByte())
        return jpeg.copyOfRange(0, 2) + exif + xmp + comment + jpeg.copyOfRange(2, jpeg.size) + trailer
    }

    private fun segment(marker: Int, payload: ByteArray): ByteArray {
        val length = payload.size + 2
        return byteArrayOf(0xFF.toByte(), marker.toByte(), (length shr 8).toByte(), length.toByte()) + payload
    }

    private fun pngChunk(type: String, data: ByteArray): ByteArray {
        val typeBytes = type.toByteArray(Charsets.ISO_8859_1)
        val crc = java.util.zip.CRC32().apply { update(typeBytes); update(data) }.value
        return java.nio.ByteBuffer.allocate(12 + data.size)
            .putInt(data.size).put(typeBytes).put(data).putInt(crc.toInt()).array()
    }

    private fun patchJpegSize(jpeg: ByteArray, width: Int, height: Int) {
        var o = 2
        while (true) {
            val marker = jpeg[o + 1].toInt() and 0xFF
            val length = ((jpeg[o + 2].toInt() and 0xFF) shl 8) or (jpeg[o + 3].toInt() and 0xFF)
            if (marker == 0xC0) {
                jpeg[o + 5] = (height shr 8).toByte(); jpeg[o + 6] = height.toByte()
                jpeg[o + 7] = (width shr 8).toByte(); jpeg[o + 8] = width.toByte()
                return
            }
            o += 2 + length
        }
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
