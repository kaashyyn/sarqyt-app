package com.sarqyt.server.service

import com.sarqyt.api.Api
import com.sarqyt.api.ErrorCode
import com.sarqyt.server.Config
import com.sarqyt.server.ApiException
import com.sarqyt.server.security.randomToken
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/**
 * Хранилище фотографий позиций.
 *
 * Файлы лежат на диске, а не в базе: картинка в строке таблицы попадает
 * в каждый дамп и в каждый бэкап, а раздавать её всё равно пришлось бы
 * отдельным запросом. Каталог примонтирован томом, поэтому переезд
 * контейнера фотографии не уносит.
 *
 * Имя файла случайное. Исходное имя с телефона не сохраняем вовсе:
 * оно бывает и «IMG_0421.jpg», и «счёт от поставщика.jpg», а ещё через
 * него приезжают `../` — а угадать чужой адрес по случайным 16 символам
 * нельзя, и перебирать их бессмысленно.
 */
class MediaService(private val config: Config) {

    private val dir: Path = Path.of(config.mediaDir).also { Files.createDirectories(it) }

    /**
     * Сохранить картинку и вернуть адрес, по которому её отдадут.
     *
     * Тип определяется по сигнатуре файла, а не по имени и не по
     * заголовку `Content-Type`: и то и другое пишет клиент, а нам этим
     * файлом потом отвечать браузеру.
     */
    fun save(bytes: ByteArray): String {
        val type = ImageType.of(bytes)
            ?: throw ApiException(
                400,
                ErrorCode.VALIDATION,
                "Это не картинка. Подойдёт JPEG, PNG или WebP — обычное фото с телефона.",
            )
        if (bytes.size > MAX_BYTES) {
            throw ApiException(
                413,
                ErrorCode.VALIDATION,
                "Фото больше ${MAX_BYTES / 1024 / 1024} МБ. Снимок с телефона обычно меньше.",
            )
        }

        val name = randomToken(16).lowercase() + "." + type.extension
        // Пишем во временный файл рядом и переименовываем: на половину
        // записанный файл иначе можно было бы получить по ссылке —
        // адрес возвращается клиенту сразу, а диск на сервере не быстрый.
        val tmp = Files.createTempFile(dir, "upload", ".part")
        try {
            Files.write(tmp, bytes)
            Files.move(tmp, dir.resolve(name), StandardCopyOption.ATOMIC_MOVE)
        } catch (e: Exception) {
            Files.deleteIfExists(tmp)
            throw e
        }

        return config.publicSiteUrl.trimEnd('/') + Api.MEDIA + "/" + name
    }

    companion object {
        /** Потолок на файл. Фотография блюда с телефона — единицы мегабайт. */
        const val MAX_BYTES = 5 * 1024 * 1024
    }
}

/**
 * Формат картинки по первым байтам.
 *
 * Три формата, которые отдаёт камера телефона и понимает любой браузер.
 * SVG сюда не входит намеренно: это документ со скриптами, и раздача
 * чужого SVG с нашего домена — это XSS на нашем домене.
 */
enum class ImageType(val extension: String) {
    JPEG("jpg"),
    PNG("png"),
    WEBP("webp"),
    ;

    companion object {
        fun of(bytes: ByteArray): ImageType? = when {
            bytes.size < 12 -> null
            bytes.startsWith(0xFF, 0xD8, 0xFF) -> JPEG
            bytes.startsWith(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) -> PNG
            // RIFF....WEBP: четыре байта размера между сигнатурами.
            bytes.startsWith(0x52, 0x49, 0x46, 0x46) &&
                bytes.copyOfRange(8, 12).contentEquals("WEBP".toByteArray()) -> WEBP
            else -> null
        }

        private fun ByteArray.startsWith(vararg prefix: Int): Boolean =
            size >= prefix.size && prefix.withIndex().all { (i, b) -> this[i] == b.toByte() }
    }
}
