package com.sarqyt.server.service

import com.sarqyt.api.Api
import com.sarqyt.api.ErrorCode
import com.sarqyt.server.Config
import com.sarqyt.server.ApiException
import com.sarqyt.server.security.randomToken
import com.sarqyt.server.db.ReviewUploads
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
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
        // Файлы, загруженные до вычистки метаданных, ещё хранят EXIF
        // с координатами — чистим на месте. Проход идемпотентный: чистый
        // файл не меняется и не перезаписывается.
        Files.list(dir).use { files ->
            files.filter { isOriginal(it) }.forEach { stripExisting(it) }
        }
        // Build display copies for existing uploads too.
        Files.list(dir).use { files ->
            files.filter { isOriginal(it) && it.fileName.toString().endsWith(".jpg") }
                .forEach { prepareDisplay(it) }
        }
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
    fun save(upload: ByteArray, reviewOwner: String? = null): String {
        val type = ImageType.of(upload)
            ?: throw ApiException(
                400,
                ErrorCode.VALIDATION,
                "Это не картинка. Подойдёт JPEG, PNG или WebP — обычное фото с телефона.",
            )
        if (upload.size > MAX_BYTES) {
            throw ApiException(
                413,
                ErrorCode.VALIDATION,
                "Фото больше ${MAX_BYTES / 1024 / 1024} МБ. Снимок с телефона обычно меньше.",
            )
        }
        // Разрешение — из заголовка, до всякой распаковки. Пять мегабайт
        // одноцветной картинки разворачиваются в гигабайты пикселей:
        // сервер и приложения всех, кто откроет отзыв, упали бы на ней.
        val (width, height) = imageDimensions(upload, type)
            ?: throw ApiException(400, ErrorCode.VALIDATION, "Не удалось прочитать фото. Попробуйте другое.")
        if (width.toLong() * height > MAX_PIXELS) {
            throw ApiException(
                400,
                ErrorCode.VALIDATION,
                "Слишком большое разрешение фото. Подойдёт обычный снимок с камеры телефона.",
            )
        }
        val bytes = stripMetadata(upload, type)
            ?: throw ApiException(400, ErrorCode.VALIDATION, "Не удалось прочитать фото. Попробуйте другое.")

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

        if (reviewOwner != null) {
            try {
                transaction {
                    ReviewUploads.insert {
                        it[fileName] = name
                        it[userId] = reviewOwner
                    }
                }
            } catch (e: Exception) {
                Files.deleteIfExists(dir.resolve(name))
                throw e
            }
        }
        prepareDisplay(dir.resolve(name))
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
     * посимвольно: `save` выдаёт только `[a-hj-np-z2-9]{16}.ext`, поэтому ни
     * `..`, ни разделитель пути сюда не пройдут. Владельца дополнительно
     * проверяем по записи загрузки: публичная ссылка не даёт права удаления.
     */
    fun delete(url: String, reviewOwner: String) {
        if (!ownsReviewPhoto(config, url, reviewOwner)) return
        if (url.isBlank()) return
        val prefix = config.publicSiteUrl.trimEnd('/') + Api.MEDIA + "/"
        if (!url.startsWith(prefix)) return
        val name = url.removePrefix(prefix).substringBefore('?')
        if (name.isEmpty() || !name.all { it.isLetterOrDigit() || it == '.' } || name.contains("..")) return
        try {
            Files.deleteIfExists(dir.resolve(name))
            Files.deleteIfExists(dir.resolve(name.substringBeforeLast('.') + "-display.jpg"))
            displayUrls.remove(url)
        } catch (e: IOException) {
            // Не повод отменять удаление аккаунта: строка в базе уже стёрта,
            // а осиротевший файл виден в журнале и убирается руками.
            log.warn("Не удалось удалить файл {} из {}", name, dir.toAbsolutePath(), e)
        }
    }

    private fun isOriginal(path: Path): Boolean {
        val name = path.fileName.toString()
        return !name.endsWith(".part") && !name.endsWith("-display.jpg") && Files.isRegularFile(path)
    }

    private fun stripExisting(file: Path) {
        try {
            val bytes = Files.readAllBytes(file)
            val type = ImageType.of(bytes) ?: return
            val clean = stripMetadata(bytes, type)
            if (clean == null) {
                log.warn("Не удалось разобрать {} — метаданные не вычищены", file.fileName)
                return
            }
            if (clean.contentEquals(bytes)) return
            val temp = Files.createTempFile(dir, "strip", ".part")
            try {
                Files.write(temp, clean)
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } finally { Files.deleteIfExists(temp) }
            log.info("Метаданные вычищены из {}", file.fileName)
        } catch (e: Exception) {
            log.warn("Не удалось вычистить метаданные из {}", file.fileName, e)
        }
    }

    private fun prepareDisplay(original: Path) {
        try {
            val name = original.fileName.toString()
            val display = dir.resolve(name.substringBeforeLast('.') + "-display.jpg")
            if (!Files.exists(display)) {
                val bytes = displayPhoto(Files.readAllBytes(original)) ?: return
                val temp = Files.createTempFile(dir, "display", ".part")
                try {
                    Files.write(temp, bytes)
                    Files.move(temp, display, StandardCopyOption.ATOMIC_MOVE)
                } finally { Files.deleteIfExists(temp) }
            }
            val prefix = config.publicSiteUrl.trimEnd('/') + Api.MEDIA + "/"
            displayUrls[prefix + name] = prefix + display.fileName.toString()
        } catch (e: Exception) {
            log.warn("Display copy unavailable for {}; keeping original", original.fileName, e)
        }
    }

    companion object {
        fun ownsReviewPhoto(config: Config, url: String, userId: String): Boolean {
            val prefix = config.publicSiteUrl.trimEnd('/') + Api.MEDIA + "/"
            if (!url.startsWith(prefix)) return false
            val name = url.removePrefix(prefix)
            if (!Regex("[a-hj-np-z2-9]{16}\\.(jpg|png|webp)").matches(name)) return false
            return transaction {
                ReviewUploads.selectAll().where {
                    (ReviewUploads.fileName eq name) and (ReviewUploads.userId eq userId)
                }.any()
            }
        }

        private val displayUrls = java.util.concurrent.ConcurrentHashMap<String, String>()
        fun displayUrl(original: String): String = displayUrls[original] ?: original

        /** Потолок на файл. Фотография блюда с телефона — единицы мегабайт. */
        const val MAX_BYTES = 5 * 1024 * 1024

        /**
         * Потолок разрешения: 50 Мп. Основная камера телефона — 12–48 Мп,
         * а 50 Мп в памяти — около 200 МБ, ещё не смертельно для сервера.
         */
        const val MAX_PIXELS = 50_000_000L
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
