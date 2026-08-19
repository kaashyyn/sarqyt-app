package com.sarqyt.server.service

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Формат, на котором говорит eGov mobile.
 *
 * Приложение приходит по нашему одноразовому адресу, забирает отсюда
 * документ, показывает его человеку, подписывает ключом ЭЦП, который
 * лежит в самом телефоне, и возвращает подпись тем же телом на тот же
 * адрес. Ни NCALayer, ни компьютера в этой цепочке нет вовсе.
 *
 * Названия полей задаёт eGov mobile, а не мы: они разбираются его кодом,
 * и переименовать здесь ничего нельзя. Отсюда `nameRu`/`nameKz`/`nameEn`
 * рядом и `@file/pdf` вместо честного `application/pdf` — это подсказка
 * приложению, чем открыть документ на предпросмотр.
 */
@Serializable
data class MgovSignPayload(
    /**
     * `CMS_WITH_DATA` — подпись с вложенным документом.
     *
     * Тот же выбор, что и для NCALayer: подпись и файл дальше живут одним
     * комплектом, и вопрос «а под чем эта подпись» не возникает ни у нас,
     * ни у проверяющего.
     */
    val signMethod: String = "CMS_WITH_DATA",
    val version: Int = 1,
    val documentsToSign: List<MgovDocument>
)

@Serializable
data class MgovDocument(
    val id: Int = 1,
    val nameRu: String,
    val nameKz: String,
    val nameEn: String,
    /** Пары «поле — значение», которые приложение показывает перед подписью. */
    val meta: List<MgovMeta> = emptyList(),
    val document: MgovFileWrapper
)

@Serializable
data class MgovMeta(val name: String, val value: String)

@Serializable
data class MgovFileWrapper(val file: MgovFile)

@Serializable
data class MgovFile(
    /**
     * `@file/pdf` — договор, пустая строка — что угодно. Приложение
     * по этой подсказке решает, чем показать документ человеку.
     */
    val mime: String = "",
    /** База64: на входе — PDF, на выходе — CMS-подпись под ним. */
    val data: String,
    @SerialName("name") val name: String? = null
)

/**
 * Диплинк, который открывает eGov mobile сразу на подписании.
 *
 * Формат задан НУЦ и разбирается Firebase Dynamic Links: `apn`/`ibi`/`isi`
 * — это адреса приложения в Google Play и App Store, чтобы человеку без
 * eGov mobile предложили его поставить, а не показали пустую страницу.
 *
 * В `link` уходит наш адрес, и в нём обязано быть слово `mgovSign`:
 * по нему приложение отличает ссылку на подписание от любой другой.
 */
fun egovDeeplink(signUrl: String): String =
    "https://mgovsign.page.link/?isi=1476128386&ibi=kz.egov.mobile&apn=kz.mobile.mgov&link=$signUrl"
