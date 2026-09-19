package com.sarqyt.server.service

import java.io.ByteArrayOutputStream

/**
 * Разбор картинки на уровне байтов: размеры и метаданные.
 *
 * Ни одна функция здесь не распаковывает пиксели. Размер читается
 * из заголовка — до того, как кто-то выделит под картинку память,
 * а метаданные вырезаются целыми блоками без перекодирования, так что
 * качество фото не страдает.
 */

/** Ширина и высота из заголовка. null — заголовок не разобрать. */
internal fun imageDimensions(bytes: ByteArray, type: ImageType): Pair<Int, Int>? = runCatching {
    when (type) {
        ImageType.JPEG -> jpegDimensions(bytes)
        ImageType.PNG -> {
            if (String(bytes, 12, 4, Charsets.ISO_8859_1) != "IHDR") return@runCatching null
            u32be(bytes, 16) to u32be(bytes, 20)
        }
        ImageType.WEBP -> webpDimensions(bytes)
    }
}.getOrNull()?.takeIf { (w, h) -> w > 0 && h > 0 }

/**
 * Та же картинка без метаданных.
 *
 * С телефона фото приезжает с EXIF: координаты места съёмки, модель
 * телефона, время. Файл потом раздаётся всем по прямой ссылке, и фото
 * бокса, снятое дома, выдавало бы адрес автора отзыва.
 *
 * Из JPEG уходят EXIF, XMP, IPTC, комментарии и приклеенные после
 * картинки кадры MPF (в них свой EXIF). Остаются цветовой профиль
 * и ориентация — без неё снимок с телефона лёг бы на бок.
 *
 * null — файл не удалось разобрать; отдавать его как есть нельзя.
 */
internal fun stripMetadata(bytes: ByteArray, type: ImageType): ByteArray? = runCatching {
    when (type) {
        ImageType.JPEG -> stripJpeg(bytes)
        ImageType.PNG -> stripPng(bytes)
        ImageType.WEBP -> stripWebp(bytes)
    }
}.getOrNull()

// ── JPEG ─────────────────────────────────────────────────────

private const val SOS = 0xDA
private const val EOI = 0xD9

private fun jpegDimensions(b: ByteArray): Pair<Int, Int>? {
    var o = 2
    while (o + 9 < b.size) {
        if (b[o] != 0xFF.toByte()) return null
        val marker = b[o + 1].toInt() and 0xFF
        if (marker == 0xFF) { o++; continue }
        if (marker == SOS || marker == EOI) return null
        val length = u16be(b, o + 2)
        // SOF0…SOF15, кроме DHT (C4), JPG (C8) и DAC (CC).
        if (marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC) {
            return u16be(b, o + 7) to u16be(b, o + 5)
        }
        o += 2 + length
    }
    return null
}

private fun stripJpeg(b: ByteArray): ByteArray? {
    if (b.size < 4) return null
    val out = ByteArrayOutputStream(b.size)
    out.write(b, 0, 2)
    val orientation = jpegOrientation(b)
    if (orientation != 1) out.write(orientationExif(orientation))

    var o = 2
    while (true) {
        if (o + 4 > b.size || b[o] != 0xFF.toByte()) return null
        val marker = b[o + 1].toInt() and 0xFF
        if (marker == 0xFF) { o++; continue }
        if (marker == SOS) break
        if (marker == EOI) return null
        val length = u16be(b, o + 2)
        if (length < 2 || o + 2 + length > b.size) return null
        if (keepJpegSegment(marker, b, o + 4, length - 2)) out.write(b, o, 2 + length)
        o += 2 + length
    }

    // С первого SOS и до EOI копируем как есть: там сжатые данные и
    // таблицы между проходами прогрессивного JPEG. Всё после EOI —
    // приклеенные кадры MPF и прочий мусор — отбрасываем.
    val end = jpegEnd(b, o) ?: return null
    out.write(b, o, end - o)
    return out.toByteArray()
}

private fun keepJpegSegment(marker: Int, b: ByteArray, start: Int, size: Int): Boolean = when (marker) {
    0xE0 -> startsWith(b, start, size, "JFIF\u0000")
    0xE2 -> startsWith(b, start, size, "ICC_PROFILE\u0000")
    0xEE -> true // Adobe: без него CMYK-файлы разъезжаются по цветам.
    in 0xE1..0xEF -> false
    0xFE -> false // COM
    else -> true
}

/** Позиция сразу за EOI, начиная с сегмента SOS в [from]. */
private fun jpegEnd(b: ByteArray, from: Int): Int? {
    var o = from
    while (o + 1 < b.size) {
        if (b[o] != 0xFF.toByte()) { o++; continue }
        val marker = b[o + 1].toInt() and 0xFF
        when {
            marker == EOI -> return o + 2
            // Байт-набивка, заполнители и маркеры рестарта внутри данных.
            marker == 0x00 || marker == 0xFF || marker in 0xD0..0xD7 -> o += if (marker == 0xFF) 1 else 2
            else -> {
                if (o + 4 > b.size) return null
                o += 2 + u16be(b, o + 2)
            }
        }
    }
    return null
}

/** Минимальный EXIF с одним тегом Orientation — больше ничего о снимке. */
private fun orientationExif(orientation: Int): ByteArray {
    val tiff = byteArrayOf(
        'M'.code.toByte(), 'M'.code.toByte(), 0, 42, 0, 0, 0, 8,
        0, 1,
        0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, orientation.toByte(), 0, 0,
        0, 0, 0, 0,
    )
    val payload = "Exif\u0000\u0000".toByteArray(Charsets.ISO_8859_1) + tiff
    val length = payload.size + 2
    return byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (length shr 8).toByte(), length.toByte()) + payload
}

// ── PNG ──────────────────────────────────────────────────────

private val PNG_METADATA = setOf("eXIf", "tEXt", "zTXt", "iTXt", "tIME")

private fun stripPng(b: ByteArray): ByteArray? {
    val out = ByteArrayOutputStream(b.size)
    out.write(b, 0, 8)
    var o = 8
    while (o + 12 <= b.size) {
        val length = u32be(b, o)
        if (length < 0 || o + 12L + length > b.size) return null
        val type = String(b, o + 4, 4, Charsets.ISO_8859_1)
        if (type !in PNG_METADATA) out.write(b, o, 12 + length)
        o += 12 + length
        if (type == "IEND") return out.toByteArray()
    }
    return null
}

// ── WebP ─────────────────────────────────────────────────────

private fun webpDimensions(b: ByteArray): Pair<Int, Int>? = when (String(b, 12, 4, Charsets.ISO_8859_1)) {
    "VP8X" -> (u24le(b, 24) + 1) to (u24le(b, 27) + 1)
    "VP8 " -> {
        if ((b[23].toInt() and 0xFF) != 0x9D || (b[24].toInt() and 0xFF) != 0x01 || (b[25].toInt() and 0xFF) != 0x2A) null
        else (u16le(b, 26) and 0x3FFF) to (u16le(b, 28) and 0x3FFF)
    }
    "VP8L" -> {
        if ((b[20].toInt() and 0xFF) != 0x2F) null
        else {
            val bits = u32le(b, 21)
            ((bits and 0x3FFF) + 1) to (((bits ushr 14) and 0x3FFF) + 1)
        }
    }
    else -> null
}

private fun stripWebp(b: ByteArray): ByteArray? {
    val riffEnd = 8L + u32le(b, 4).toLong().and(0xFFFFFFFFL)
    if (riffEnd > b.size || riffEnd < 12) return null
    val out = ByteArrayOutputStream(b.size)
    out.write(b, 0, 12)
    var o = 12
    while (o + 8 <= riffEnd) {
        val fourcc = String(b, o, 4, Charsets.ISO_8859_1)
        val size = u32le(b, o + 4)
        val padded = size + (size and 1)
        if (size < 0 || padded < 0 || o + 8L + padded > riffEnd) return null
        when (fourcc) {
            "EXIF", "XMP " -> Unit
            "VP8X" -> {
                val chunk = b.copyOfRange(o, o + 8 + padded)
                // Флаги «есть EXIF» и «есть XMP»: блоков больше нет.
                chunk[8] = (chunk[8].toInt() and 0x08.inv() and 0x04.inv()).toByte()
                out.write(chunk)
            }
            else -> out.write(b, o, 8 + padded)
        }
        o += 8 + padded
    }
    val result = out.toByteArray()
    val riffSize = result.size - 8
    result[4] = riffSize.toByte()
    result[5] = (riffSize shr 8).toByte()
    result[6] = (riffSize shr 16).toByte()
    result[7] = (riffSize shr 24).toByte()
    return result
}

// ── Байты ────────────────────────────────────────────────────

private fun startsWith(b: ByteArray, start: Int, size: Int, prefix: String): Boolean =
    size >= prefix.length && String(b, start, prefix.length, Charsets.ISO_8859_1) == prefix

private fun u16be(b: ByteArray, o: Int): Int = ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)

private fun u32be(b: ByteArray, o: Int): Int = (u16be(b, o) shl 16) or u16be(b, o + 2)

private fun u16le(b: ByteArray, o: Int): Int = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

private fun u24le(b: ByteArray, o: Int): Int = u16le(b, o) or ((b[o + 2].toInt() and 0xFF) shl 16)

private fun u32le(b: ByteArray, o: Int): Int = u24le(b, o) or ((b[o + 3].toInt() and 0xFF) shl 24)
