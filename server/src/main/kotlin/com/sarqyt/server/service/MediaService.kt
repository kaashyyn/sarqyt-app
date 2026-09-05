package com.sarqyt.server.service

import com.sarqyt.api.Api
import com.sarqyt.api.ErrorCode
import com.sarqyt.server.Config
import com.sarqyt.server.ApiException
import com.sarqyt.server.security.randomToken
import org.slf4j.LoggerFactory
import java.io.IOException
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
private val log = LoggerFactory.getLogger("MediaService")

class MediaService(private val config: Config) {

    private val dir: Path = Path.of(config.mediaDir).also { Files.createDirectories(it) }

    init {
        // Каталог может существовать и при этом быть чужим: именованный том
        // Docker наследует владельца от каталога в образе, а процесс ходит
        // под непривилегированным пользователем. Тогда всё поднимается как
        // обычно, и ломается только загрузка фото — раз в неделю, у партнёра,
        // без единой строки в журнале до самого падения.
        if (!Files.isWritable(dir)) {
            log.error(
                "Каталог фотографий {} недоступен для записи — загрузка фото будет падать. " +
                    "Проверь владельца тома: он должен принадлежать пользователю, под которым идёт процесс.",
                dir.toAbsolutePath(),
            )
        }
    }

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
        val tmp = try {
            Files.createTempFile(dir, "upload", ".part")
        } catch (e: IOException) {
            // Чаще всего это права на каталог, а не поломка диска. Общая
            // «внутренняя ошибка сервера» здесь стоила бы недели переписки
            // с партнёром, который считает, что дело в его фотографии.
            log.error("Не удалось записать фото в {}", dir.toAbsolutePath(), e)
            throw ApiException(
                500,
                ErrorCode.INTERNAL,
                "Не удалось сохранить фото на сервере. Мы уже видим эту ошибку — напишите нам, если она повторится.",
            )
        }
        try {
            Files.write(tmp, bytes)
            Files.move(tmp, dir.resolve(name), StandardCopyOption.ATOMIC_MOVE)
        } catch (e: Exception) {
            Files.deleteIfExists(tmp)
            throw e
        }

        return config.publicSiteUrl.trimEnd('/') + Api.MEDIA + "/" + name
    }

    /**
     * Удалить картинку по адресу, который когда-то вернул [save].
     *
     * Нужно при удалении аккаунта: фотография в отзыве — это данные
     * человека, и она лежит в каталоге, который раздаётся всем по прямой
     * ссылке. Стереть строку в базе и оставить файл на диске значило бы
     * удалить аккаунт только на словах.
     *
     * Чужой адрес игнорируем, а имя берём последним сегментом и проверяем
     * посимвольно: `save` выдаёт только `[0-9a-f]{32}.ext`, поэтому ни
     * `..`, ни разделитель пути сюда не пройдут.
     */
    fun delete(url: String) {
        if (url.isBlank()) return
        val prefix = config.publicSiteUrl.trimEnd('/') + Api.MEDIA + "/"
        if (!url.startsWith(prefix)) return
        val name = url.removePrefix(prefix).substringBefore('?')
        if (name.isEmpty() || !name.all { it.isLetterOrDigit() || it == '.' } || name.contains("..")) return
        try {
            Files.deleteIfExists(dir.resolve(name))
        } catch (e: IOException) {
            // Не повод отменять удаление аккаунта: строка в базе уже стёрта,
            // а осиротевший файл виден в журнале и убирается руками.
            log.warn("Не удалось удалить файл {} из {}", name, dir.toAbsolutePath(), e)
        }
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
