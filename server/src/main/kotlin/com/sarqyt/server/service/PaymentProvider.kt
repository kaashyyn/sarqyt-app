package com.sarqyt.server.service

import com.sarqyt.api.ErrorCode
import com.sarqyt.api.PaymentProvider as ProviderId
import com.sarqyt.server.ApiException
import com.sarqyt.server.Config

/**
 * Данные, которые приложение получает, чтобы человек мог заплатить.
 *
 * @param provider кто в итоге проводит платёж. Не всегда совпадает с
 *   [PaymentProvider.id]: QR-провайдер при отказе шлюза возвращает
 *   ручной счёт, и в платеже должен остаться след того, что случилось
 *   на самом деле, а не того, что было настроено
 * @param url страница или диплинк оплаты; пусто, если платить по ссылке нельзя
 * @param manual счёт выставляет человек через Kaspi Pay, автоматической
 *   оплаты нет — клиент показывает «ждите счёт», а не кнопку
 * @param simulated деньги не берутся вовсе, платёж закрывается сразу
 * @param providerRef номер платежа на стороне провайдера, если он известен
 *   уже сейчас. По нему вебхук находит наш платёж
 * @param expiresAt срок жизни оплаты, назначенный провайдером. null —
 *   провайдер срока не назначает, и действует наш собственный
 */
data class Checkout(
    val provider: ProviderId,
    val url: String = "",
    val manual: Boolean = false,
    val simulated: Boolean = false,
    val providerRef: String = "",
    val expiresAt: java.time.Instant? = null,
)

/**
 * Способ, которым заказ превращается в деньги.
 *
 * Вынесен из [OrderService] отдельным типом, потому что режимов уже три,
 * и каждый раньше проверялся своим `if (config.paymentsManual)` в середине
 * бизнес-логики: добавить четвёртый значило пройтись по всем таким местам.
 */
interface PaymentProvider {

    /** Что записать в платёж — по нему потом видно, через кого шли деньги. */
    val id: ProviderId

    /**
     * Подготовить оплату уже созданного платежа.
     *
     * @param paymentId наш идентификатор платежа
     * @param amount сумма в тиынах-целых (₸), посчитанная сервером
     */
    fun checkout(paymentId: String, amount: Int): Checkout

    /**
     * Спросить провайдера, чем кончился платёж [providerRef].
     *
     * Нужен там, где мы собираемся признать платёж несостоявшимся по
     * своему таймеру: у провайдера мог потеряться вебхук, и тогда наш
     * таймер отберёт бокс у человека, который уже заплатил.
     *
     * По умолчанию — null: спрашивать некого. Так у ручного режима
     * (там ответ знает только человек) и у симуляции.
     */
    fun paymentStatus(providerRef: String): ProviderPaymentStatus? = null
}

/**
 * Симуляция: платёж подтверждается сразу после создания.
 *
 * Единственный режим, в котором заказ появляется без денег, поэтому
 * [Config.validate] не даёт включить его на публичном сервере без
 * явного `ALLOW_DEMO_MODE`.
 */
object SimulatedProvider : PaymentProvider {
    override val id = ProviderId.MANUAL
    override fun checkout(paymentId: String, amount: Int) = Checkout(provider = id, simulated = true)
}

/**
 * Удалённый счёт Kaspi Pay: человек из заведения выставляет счёт на номер
 * покупателя прямо в приложении Kaspi Pay, а оплату отмечает в админке.
 *
 * Ссылки, по которой покупатель заплатил бы сам, в этом режиме не
 * существует — рисовать её значит врать в интерфейсе.
 */
object ManualKaspiProvider : PaymentProvider {
    override val id = ProviderId.MANUAL
    override fun checkout(paymentId: String, amount: Int) = Checkout(provider = id, manual = true)
}

/**
 * Боевая интеграция с Kaspi.
 *
 * ВАЖНО про статус этого класса. Публичной спецификации приёма платежей
 * у Kaspi нет: страница kaspi.kz/webpay/partnership — это форма заявки,
 * а открытая документация в Kaspi Гиде описывает API Магазина (заказы
 * маркетплейса), а не эквайринг. Адреса, формат запроса, схему подписи
 * и состав вебхука Kaspi выдаёт партнёру после подписания договора.
 *
 * Поэтому здесь нет придуманного протокола. Раньше на этом месте стояла
 * ссылка вида `https://kaspi.kz/pay/sarqyt?order=…&amount=…` — она никуда
 * не ведёт, и в бою покупатель упирался бы в 404 вместо оплаты.
 *
 * Что нужно сделать, когда договор подписан и реквизиты получены:
 *  1. Заполнить [checkout] реальным вызовом создания счёта по спецификации
 *     Kaspi (адрес берётся из `KASPI_API_URL`, авторизация — из
 *     `KASPI_CLIENT_ID` / `KASPI_CLIENT_SECRET`).
 *  2. Сверить формат подписи вебхука с тем, что проверяет
 *     `Route.orderRoutes` (сейчас HMAC-SHA256 от «метка времени.тело»).
 *  3. Сверить имена полей вебхука с [com.sarqyt.server.routes.KaspiWebhook].
 *
 * Всё остальное — резерв бокса, идемпотентность, сверка суммы и валюты,
 * транзакция подтверждения — от протокола не зависит и уже работает.
 */
class KaspiWebPayProvider(private val config: Config) : PaymentProvider {

    override val id = ProviderId.KASPI

    override fun checkout(paymentId: String, amount: Int): Checkout {
        // Отдать пустую ссылку молча нельзя: приложение покажет кнопку
        // «Оплатить», которая никуда не ведёт, и человек решит, что
        // сломался телефон. Лучше честная ошибка на сервере.
        throw ApiException(
            503,
            ErrorCode.PAYMENT_FAILED,
            "Онлайн-оплата Kaspi ещё не подключена. Включите ручной режим (PAYMENTS_MANUAL=true) " +
                "или завершите подключение эквайринга.",
        )
    }
}

/**
 * QR-оплата Kaspi через шлюз I-Pay — основной способ приёма денег.
 *
 * Покупатель получает ссылку `pay.kaspi.kz/pay/…` и платит сам: человек
 * у кассы из схемы уходит совсем, а вместе с ним — очередь на выставление
 * счёта и риск, что заказ придёт ночью и его никто не разберёт.
 *
 * Отказ шлюза не отменяет заказ. Кончилась подписка, исчерпан лимит
 * платежей за период, порвалась сессия кассы, не ответила сеть — во всех
 * этих случаях платёж уходит в [fallback], то есть к ручному счёту через
 * админку. Так работало до QR, и это рабочий путь, а не заглушка.
 *
 * Почему не бросить ошибку. Все перечисленные отказы наступают разом для
 * всех покупателей и в самый неудачный момент: подписка кончается по
 * календарю, лимит — в час пик. Исключение здесь означало бы «заказы
 * больше не оформляются», хотя оформить их можно — просто иначе.
 */
class IPayProvider(
    private val client: IPayClient,
    /** Куда уходит оплата, когда шлюз не смог. */
    private val fallback: PaymentProvider,
    private val audit: PaymentAudit = PaymentAudit.NONE,
) : PaymentProvider {

    override val id = ProviderId.IPAY

    override fun checkout(paymentId: String, amount: Int): Checkout =
        when (val created = client.createQr(amount)) {
            is QrCreation.Created -> Checkout(
                provider = id,
                url = created.payUrl,
                providerRef = created.operationId,
                expiresAt = created.expiresAt,
            )

            is QrCreation.Unavailable -> {
                // В журнал — код отказа, а не текст: по коду видно, чинить
                // подписку, кассу или сеть, и по нему же в админке заметно,
                // что весь вечер идёт мимо QR.
                audit.record(
                    PaymentEvent.PROVIDER_FALLBACK,
                    paymentId,
                    "QR не создан (${created.code}) — ручной счёт",
                )
                fallback.checkout(paymentId, amount)
            }
        }

    override fun paymentStatus(providerRef: String): ProviderPaymentStatus? =
        client.paymentStatus(providerRef)
}

/** Какой провайдер работает при текущей конфигурации. */
fun paymentProvider(config: Config, audit: PaymentAudit = PaymentAudit.NONE): PaymentProvider = when {
    config.paymentsSimulated -> SimulatedProvider
    config.ipayEnabled -> IPayProvider(
        client = IPayClient(
            apiKey = config.ipayApiKey,
            cashierId = config.ipayCashierId,
            baseUrl = config.ipayApiUrl,
        ),
        // Ручной счёт как запасной путь, а не «ошибка оплаты».
        // Config.validate не даёт включить QR без PAYMENTS_MANUAL,
        // поэтому запасной путь здесь всегда настоящий.
        fallback = ManualKaspiProvider,
        audit = audit,
    )
    config.paymentsManual -> ManualKaspiProvider
    else -> KaspiWebPayProvider(config)
}
