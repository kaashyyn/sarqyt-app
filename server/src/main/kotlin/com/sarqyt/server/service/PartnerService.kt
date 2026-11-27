package com.sarqyt.server.service

import com.sarqyt.api.ApplicationStatus
import com.sarqyt.api.ErrorCode
import com.sarqyt.api.MerchantRole
import com.sarqyt.api.MerchantUserDto
import com.sarqyt.api.PartnerApplicationRequest
import com.sarqyt.api.PartnerApplicationResponse
import com.sarqyt.api.PartnerAuthResponse
import com.sarqyt.server.ApiException
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.PartnerApplications
import com.sarqyt.server.security.randomToken
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.slf4j.LoggerFactory
import java.time.Instant

private val log = LoggerFactory.getLogger("Partner")

/**
 * Вход владельца заведения в кабинет по своей почте.
 *
 * Код заведения (`Api.Merchant.LOGIN`) остаётся: им пользуется планшет
 * в зале. Но код один на всех, его нельзя отобрать у уволившегося
 * кассира — а почту можно, поэтому владелец входит по ней.
 */
class PartnerService(
    private val auth: AuthService,
    private val merchants: MerchantService,
    /** Для уведомления в Telegram о новой заявке. null — без уведомлений (тесты). */
    private val config: com.sarqyt.server.Config? = null,
) {

    /**
     * Отправка кода на почту владельца.
     *
     * Незнакомому номеру отказываем сразу, не отправляя ничего: каждое
     * сообщение в Telegram стоит денег, и платить за перебор чужих
     * номеров мы не будем. То, что номер привязан к заведению, узнаёт
     * только тот, кто этот номер и так знает.
     */
    fun requestCode(rawEmail: String): String? {
        val address = normalizeEmail(rawEmail)
        // Ответ одинаков для привязанного и непривязанного номера.
        // Раньше здесь летел 401 «номер не привязан», и эндпоинт работал
        // проверялкой «этот телефон — владелец заведения?»: список кафе
        // из 2ГИС прогонялся через него и превращался в список целей
        // для SIM-swap и фишинга «Sarqyt: подтвердите код».
        val merchantId = findOwner(address)
        if (merchantId == null) {
            log.info("Код кабинета запросили на непривязанный адрес {}", maskEmail(address))
            return null
        }
        return auth.requestCode(rawEmail, AuthService.CodePurpose.PARTNER)
    }

    /** Проверка кода и выдача токена кабинета. */
    fun verify(
        rawEmail: String,
        code: String,
        device: AuthService.DeviceInfo = AuthService.DeviceInfo.UNKNOWN,
        source: String = "service",
    ): PartnerAuthResponse {
        val address = normalizeEmail(rawEmail)
        // Reveal ownership only after proving access to this mailbox. User
        // and App Review codes cannot be reused for a merchant session.
        auth.consumeCode(address, code, AuthService.CodePurpose.PARTNER, source)
        val merchantId = requireOwner(address)

        val merchant = merchants.merchant(merchantId)
            ?: throw ApiException(401, ErrorCode.UNAUTHORIZED, "Заведение не найдено")

        return PartnerAuthResponse(
            token = auth.issueToken(merchantId, subjectType = "merchant", device = device, merchantOwnerEmail = address),
            merchant = merchant,
            user = MerchantUserDto(
                email = address,
                name = merchant.name,
                // Роли сотрудников появятся вместе с остальным кабинетом;
                // пока по телефону входит только владелец.
                role = MerchantRole.OWNER,
            ),
        )
    }

    /**
     * Приём заявки на подключение.
     *
     * Ничего не подтверждает и никого не создаёт: заявку смотрит человек.
     * Задача метода — не потерять её и не дать залить базу мусором.
     */
    fun apply(request: PartnerApplicationRequest, ip: String): PartnerApplicationResponse {
        val name = request.name.trim()
        if (name.length < 2) {
            throw ApiException(400, ErrorCode.VALIDATION, "Укажите название заведения")
        }
        if (request.categories.isEmpty()) {
            throw ApiException(400, ErrorCode.VALIDATION, "Выберите хотя бы одну категорию")
        }
        // Нормализуем тем же правилом, что и везде: заявка и будущая
        // привязка владельца должны сойтись по одному виду номера.
        val phone = auth.normalizePhone(request.phone)
        // Почту нормализуем тем же правилом, что и вход: заявка и будущая
        // привязка владельца должны сойтись по одному виду адреса.
        val ownerEmail = normalizeEmail(request.email)
        val city = request.city.trim().ifEmpty {
            throw ApiException(400, ErrorCode.VALIDATION, "Укажите город")
        }

        val id = "AP-" + randomToken(6)
        transaction {
            PartnerApplications.insert {
                it[PartnerApplications.id] = id
                it[PartnerApplications.name] = name.take(150)
                it[categories] = request.categories.joinToString(",") { c -> c.name }.take(200)
                it[PartnerApplications.city] = city.take(50)
                it[address] = request.address.trim().take(500)
                it[contactName] = request.contactName.trim().take(100)
                it[PartnerApplications.email] = ownerEmail
                it[PartnerApplications.phone] = phone
                it[bin] = request.bin.trim().filter(Char::isDigit).take(20)
                it[comment] = request.comment.trim().take(1000)
                it[status] = ApplicationStatus.PENDING
                it[createdAt] = Instant.now()
                it[createdIp] = ip.take(45)
            }
        }

        log.info("Заявка {} от «{}», {}, почта {}", id, name, city, maskEmail(ownerEmail))

        // Заявка ждёт человека: без уведомления её находили, только открыв
        // админку, а заведение тем временем решало, что его не заметили.
        // Почту и телефон, как и в остальных уведомлениях, не шлём — они
        // в админке, где заявку и одобряют.
        config?.let { cfg ->
            runCatching {
                transaction {
                    queueTelegramAlert(cfg, "application:$id", buildString {
                        appendLine("🏪 Новая заявка на подключение")
                        appendLine("Заведение: ${name.take(150)}")
                        appendLine("Город: ${city.take(50)}")
                        if (request.address.isNotBlank()) appendLine("Адрес: ${request.address.trim().take(200)}")
                        appendLine("Категории: ${request.categories.joinToString(", ") { c -> c.name.lowercase() }}")
                        if (request.contactName.isNotBlank()) appendLine("Контакт: ${request.contactName.trim().take(100)}")
                        appendLine("Заявка: $id")
                        append("Одобрить: админка → Заявки. Код кабинета уйдёт владельцу на почту сам.")
                    })
                }
            }.onFailure { e -> log.warn("Не удалось поставить уведомление о заявке {}: {}", id, e.message) }
        }
        return PartnerApplicationResponse(id = id, status = ApplicationStatus.PENDING)
    }

    /** @return id заведения, к которому привязан номер, либо null. */
    private fun findOwner(address: String): String? = transaction {
        Merchants.selectAll()
            .where { (Merchants.ownerEmail eq address) and (Merchants.active eq true) }
            .limit(1)
            .map { it[Merchants.id] }
            .firstOrNull()
    }

    /** То же, но для шага проверки кода, где отказ уже ничего не выдаёт. */
    private fun requireOwner(address: String): String = findOwner(address)
        ?: throw ApiException(
            401,
            ErrorCode.UNAUTHORIZED,
            "Этот адрес не привязан ни к одному заведению. Напишите нам — привяжем.",
        )

    /** В логи номер целиком не пишем: логи читает больше людей, чем базу. */
    private fun maskPhone(phone: String): String =
        if (phone.length < 6) "***" else phone.take(4) + "***" + phone.takeLast(2)
}
