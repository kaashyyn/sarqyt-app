package com.sarqyt.server.service

import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlin.math.roundToInt

/** Smaller JPEG for catalogue cards. Original uploads remain available. */
internal fun displayPhoto(bytes: ByteArray): ByteArray? {
    if (bytes.size < 180_000 || ImageType.of(bytes) != ImageType.JPEG) return null
    val source = decodeForDisplay(bytes) ?: return null
    val scale = minOf(1.0, 1000.0 / maxOf(source.width, source.height))
    val width = (source.width * scale).roundToInt().coerceAtLeast(1)
    val height = (source.height * scale).roundToInt().coerceAtLeast(1)
    val orientation = jpegOrientation(bytes)
    val swap = orientation in 5..8
    val target = BufferedImage(if (swap) height else width, if (swap) width else height, BufferedImage.TYPE_INT_RGB)
    val graphics = target.createGraphics()
    try {
        graphics.color = Color.WHITE
        graphics.fillRect(0, 0, target.width, target.height)
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        when (orientation) {
            2 -> { graphics.translate(width, 0); graphics.scale(-1.0, 1.0) }
            3 -> { graphics.translate(width, height); graphics.rotate(Math.PI) }
            4 -> { graphics.translate(0, height); graphics.scale(1.0, -1.0) }
            5 -> { graphics.rotate(Math.PI / 2); graphics.scale(1.0, -1.0) }
            6 -> { graphics.translate(height, 0); graphics.rotate(Math.PI / 2) }
            7 -> { graphics.translate(height, width); graphics.rotate(Math.PI / 2); graphics.scale(-1.0, 1.0) }
            8 -> { graphics.translate(0, width); graphics.rotate(-Math.PI / 2) }
        }
        graphics.drawImage(source, 0, 0, width, height, null)
    } finally { graphics.dispose() }
    val output = ByteArrayOutputStream()
    val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
    try {
        ImageIO.createImageOutputStream(output).use { stream ->
            writer.output = stream
            val params = writer.defaultWriteParam.apply {
                compressionMode = ImageWriteParam.MODE_EXPLICIT
                compressionQuality = 0.80f
            }
            writer.write(null, IIOImage(target, null, null), params)
        }
    } finally { writer.dispose() }
    return output.toByteArray().takeIf { it.size < bytes.size }
}

/**
 * Декодирование с прореживанием.
 *
 * `ImageIO.read` выделяет память под картинку целиком: JPEG размером
 * 20000×20000 из одного цвета весит пару мегабайт, а в памяти занимает
 * полтора гигабайта — больше всей кучи сервера. Для копии в 1000 точек
 * столько не нужно: читаем каждую N-ю точку, и память ограничена
 * примерно 2000×2000 при любом исходнике.
 */
private fun decodeForDisplay(bytes: ByteArray): BufferedImage? {
    val reader = ImageIO.getImageReadersByFormatName("jpeg").next()
    try {
        ImageIO.createImageInputStream(ByteArrayInputStream(bytes)).use { input ->
            reader.input = input
            val longest = maxOf(reader.getWidth(0), reader.getHeight(0))
            val step = maxOf(1, longest / DECODE_TARGET)
            val params = reader.defaultReadParam.apply { setSourceSubsampling(step, step, 0, 0) }
            return reader.read(0, params)
        }
    } finally { reader.dispose() }
}

/** Сторона, до которой прореживаем перед плавным уменьшением до 1000. */
private const val DECODE_TARGET = 2000

/** Read EXIF orientation before stripping metadata from the display copy. */
internal fun jpegOrientation(bytes: ByteArray): Int = runCatching {
    var offset = 2
    while (offset + 4 < bytes.size && bytes[offset] == 0xff.toByte()) {
        val marker = bytes[offset + 1].toInt() and 255
        if (marker == 0xda || marker == 0xd9) break
        val length = ((bytes[offset + 2].toInt() and 255) shl 8) or (bytes[offset + 3].toInt() and 255)
        if (length < 2 || offset + 2 + length > bytes.size) break
        val start = offset + 4
        if (marker == 0xe1 && length >= 16 && String(bytes, start, 6, Charsets.ISO_8859_1) == "Exif\u0000\u0000") {
            val tiff = start + 6
            val buffer = ByteBuffer.wrap(bytes, tiff, length - 8).slice()
            buffer.order(if (buffer.get(0) == 'I'.code.toByte()) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN)
            val directory = buffer.getInt(4)
            val count = buffer.getShort(directory).toInt() and 65535
            for (i in 0 until count) {
                val entry = directory + 2 + i * 12
                if ((buffer.getShort(entry).toInt() and 65535) == 0x0112) {
                    return@runCatching (buffer.getShort(entry + 8).toInt() and 65535).coerceIn(1, 8)
                }
            }
        }
        offset += length + 2
    }
    1
}.getOrDefault(1)
