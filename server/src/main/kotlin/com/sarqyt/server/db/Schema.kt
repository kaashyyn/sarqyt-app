package com.sarqyt.server.db

import com.sarqyt.api.ApplicationStatus
import com.sarqyt.api.ContractStatus
import com.sarqyt.api.MobileSignStatus
import com.sarqyt.api.DEFAULT_SERVICE_FEE
import com.sarqyt.api.KZT
import com.sarqyt.api.PaymentProvider
import com.sarqyt.api.PaymentStatus
import com.sarqyt.api.PayoutStatus
import com.sarqyt.api.SupportAuthor
import com.sarqyt.api.SupportTicketStatus
import com.sarqyt.model.Category
import com.sarqyt.model.Gender
import com.sarqyt.model.ListingKind
import com.sarqyt.model.OrderStatus
import org.jetbrains.exposed.dao.id.LongIdTable
import org.jetbrains.exposed.sql.Table
import org.jetbrains.exposed.sql.javatime.timestamp

/**
 * Схема БД по BACKEND_TZ.md §3.
 *
 * Типы подобраны так, чтобы один и тот же DDL работал и в PostgreSQL,
 * и в H2 в режиме совместимости: UUID генерируются в коде, а не
 * через gen_random_uuid(), и нет специфичных для Postgres расширений.
 */

object Users : Table("users") {
    val id = varchar("id", 36)
    /**
     * Ключ входа. Telegram Gateway берёт деньги вперёд и в Казахстане
     * недоступен без Fragment, поэтому канал доставки кода — почта,
     * а адрес стал тем, чем раньше был телефон.
     *
     * Nullable ради строк, заведённых до переезда: у них почты нет, пока
     * человек не войдёт снова. Уникальность при этом сохраняется —
     * NULL в уникальном индексе не конфликтуют друг с другом.
     */
    val email = varchar("email", 200).nullable().uniqueIndex()
    /**
     * Телефон. Больше не подтверждается кодом и не является ключом: его
     * спрашивают в онбординге, чтобы заведение могло позвонить, если
     * с заказом что-то не так. Выдачу опознаёт код и QR, а не номер,
     * поэтому неподтверждённый телефон ничего не ломает.
     */
    val phone = varchar("phone", 20).nullable().uniqueIndex()
    val firstName = varchar("first_name", 100).default("")
    val lastName = varchar("last_name", 100).default("")
    val gender = enumerationByName("gender", 16, Gender::class).nullable()
    val age = integer("age").nullable()
    val city = varchar("city", 50).nullable()
    val createdAt = timestamp("created_at")
    val lastSeenAt = timestamp("last_seen_at").nullable()
    /**
     * Момент отзыва сессий. Токен, выданный раньше, больше не принимается —
     * без этого «выйти» означало лишь стереть токен на своём устройстве,
     * а украденный работал ещё месяц.
     */
    val sessionsRevokedAt = timestamp("sessions_revoked_at").nullable()
    /** Аккаунт удалён пользователем: ПДн стёрты, заказы обезличены. */
    val deletedAt = timestamp("deleted_at").nullable()

    /**
     * Код блогера, по чьей ссылке пришёл человек.
     *
     * Ссылка на [ReferralCodes] не ставится намеренно: код могут удалить
     * из панели, а история «этого привёл вот тот» от этого не должна
     * рассыпаться внешним ключом. Пишется один раз и больше не меняется —
     * см. `ReferralService.attach`.
     */
    val referredBy = varchar("referred_by", 32).nullable()
    val referredAt = timestamp("referred_at").nullable()

    /**
     * Чем код доехал: сам (Install Referrer), по открытой ссылке или
     * набран руками. Это разница между измерением и словами человека,
     * и в отчёте блогеру она видна отдельной цифрой.
     */
    val referralSource = varchar("referral_source", 20).default("")

    /**
     * Согласие на рекламные пуши («новый бокс рядом», рассылки из панели).
     * Закон о рекламе требует предварительного согласия получателя, поэтому
     * по умолчанию null — не согласен. Время ставится, когда человек сам
     * включил тумблер «Новые боксы», и стирается, когда выключил.
     */
    val marketingPushAt = timestamp("marketing_push_at").nullable()

    /**
     * Какую редакцию условий и политики человек принял и когда — доказательство
     * согласия на обработку ПДн (ст. 8 Закона о ПДн). Обновляется при каждом
     * входе по коду: сноска «Продолжая, вы соглашаетесь…» стоит на экране входа.
     */
    val termsVersion = varchar("terms_version", 20).nullable()
    val termsAcceptedAt = timestamp("terms_accepted_at").nullable()

    /**
     * Постоянные идентификаторы человека у Google и Apple (claim `sub`).
     *
     * Ключ входа через эти кнопки — именно `sub`, а не почта: Apple отдаёт
     * почту, а человек может её сменить или скрыть, а `sub` у одного
     * приложения не меняется никогда. Почта используется только чтобы
     * при первом входе найти уже существующий аккаунт.
     */
    val googleSub = varchar("google_sub", 255).nullable().uniqueIndex()
    val appleSub = varchar("apple_sub", 255).nullable().uniqueIndex()

    override val primaryKey = PrimaryKey(id)

    init {
        // «Кого привёл этот блогер» — основной запрос отчёта.
        index(false, referredBy)
    }
}

/**
 * Ссылки блогеров.
 *
 * Код — он же первичный ключ: он произносится вслух, набирается руками
 * и должен быть единственным. Числового id рядом нет намеренно, иначе
 * появилась бы возможность завести два «aizhan» с разными id.
 */
object ReferralCodes : Table("referral_codes") {
    /** Всегда в нижнем регистре, см. `normalizeReferralCode`. */
    val code = varchar("code", 32)
    val blogger = varchar("blogger", 120)
    /** Заметка для себя: канал, охват, условия. Наружу не уходит. */
    val note = varchar("note", 200).default("")

    /**
     * Сколько платим за один состоявшийся заказ приведённого человека, ₸.
     *
     * Хранится в самом коде, а не в общей настройке: у блогеров условия
     * разные, и смена ставки не должна задним числом пересчитывать то,
     * что уже пообещали. Ноль — сотрудничество без выплат (бартер).
     */
    val rewardPerOrder = integer("reward_per_order").default(0)

    /**
     * Выключенная ссылка перестаёт вести в стор и отдаёт обычную
     * страницу «скачать приложение». Не удаляем: удаление кода стёрло бы
     * и то, что по нему уже пришло.
     */
    val active = bool("active").default(true)
    val createdAt = timestamp("created_at")

    override val primaryKey = PrimaryKey(code)
}

/**
 * Переходы по ссылкам.
 *
 * Строка на клик — это единственный способ отличить «блогер выложил, но
 * никто не пошёл» от «пошли, но не поставили». Адрес хранится хэшем,
 * а не как есть: считать конверсию по нему не нужно, а IP покупателя —
 * персональные данные, и сырых адресов в базе быть не должно.
 */
object ReferralClicks : LongIdTable("referral_clicks") {
    val code = varchar("code", 32)
    val platform = varchar("platform", 10)
    /** HMAC от адреса. Пусто, если адрес определить не удалось. */
    val ipHash = varchar("ip_hash", 64).default("")
    /** Обрезанный User-Agent: по нему видно ботов, которые «кликают» превью. */
    val userAgent = varchar("user_agent", 200).default("")
    val createdAt = timestamp("created_at")

    init {
        index(false, code)
        index(false, createdAt)
    }
}

/**
 * Одноразовые коды входа. Хранится хэш, не сам код.
 *
 * Ключ — «идентификатор»: адрес почты в нижнем регистре у покупателей
 * и владельцев, а не телефон. Отдельная таблица, а не переделанная
 * [AuthCodes], намеренно: сменить первичный ключ существующей таблицы
 * миграцией «добавь недостающие колонки» нельзя, а ронять живые коды
 * ради переезда незачем — они протухнут сами за пять минут.
 */
object LoginCodes : Table("login_codes") {
    val identity = varchar("identity", 200)
    val codeHash = varchar("code_hash", 64)
    val expiresAt = timestamp("expires_at")
    val attempts = integer("attempts").default(0)
    val createdAt = timestamp("created_at")

    override val primaryKey = PrimaryKey(identity)
}

/**
 * Коды входа по телефону из эпохи Telegram Gateway.
 *
 * Не используется с переездом на почту. Оставлена, чтобы миграция не
 * трогала данные: дропнуть её можно отдельным шагом, когда станет ясно,
 * что откатываться не придётся.
 */
object AuthCodes : Table("auth_codes") {
    val phone = varchar("phone", 20)
    val codeHash = varchar("code_hash", 64)
    val expiresAt = timestamp("expires_at")
    val attempts = integer("attempts").default(0)
    val createdAt = timestamp("created_at")
    /**
     * Идентификатор сообщения в Telegram Gateway. Нужен, чтобы после
     * успешного входа отозвать код из чата: пользоваться им больше нельзя,
     * а лежать он там будет.
     */
    val requestId = varchar("request_id", 64).nullable()

    override val primaryKey = PrimaryKey(phone)
}

object Merchants : Table("merchants") {
    val id = varchar("id", 36)
    val name = varchar("name", 150)
    val category = enumerationByName("category", 24, Category::class)
    val city = varchar("city", 50)
    val lat = double("lat")
    val lng = double("lng")
    val address = text("address")
    val rating = float("rating").default(4.8f)
    /**
     * Сколько отзывов сложилось в [rating]. Пересчитывается вместе с ним
     * при каждой новой оценке (см. `ReviewService`).
     *
     * Хранится рядом, а не считается запросом на каждую карточку витрины:
     * витрина отдаёт десятки боксов за раз, и COUNT по отзывам на каждый
     * из них — лишний проход по таблице ради одного числа.
     */
    val reviewCount = integer("review_count").default(0)
    val imageUrl = text("image_url")
    /**
     * Сервисный сбор Sarqyt App за бокс, ₸: его платит покупатель сверх
     * цены, заведению уходит полная цена. Раньше здесь лежал процент
     * от выручки заведения (commission_pct) — та колонка осталась в базе
     * неиспользуемой и заполняется своим DEFAULT.
     */
    val serviceFee = integer("commission_per_box").default(DEFAULT_SERVICE_FEE)
    /**
     * Код входа в кабинет: хранится как HMAC, а не открытым текстом —
     * дамп базы больше не даёт доступа во все кабинеты сразу.
     */
    val loginCodeHash = varchar("login_code_hash", 64).nullable().uniqueIndex()
    /**
     * Старая колонка с кодом в открытом виде. Оставлена только ради
     * миграции существующих заведений (см. [migrateLoginCodes]); после
     * первого запуска новой версии всегда null.
     */
    val loginCode = varchar("login_code", 32).nullable()
    /**
     * Телефон владельца — только для связи. Входил он по нему, пока код
     * шёл в Telegram; теперь вход по [ownerEmail].
     *
     * Не уникален: у двух филиалов одного владельца номер общий.
     * Уникальность снимает [dropOwnerPhoneUnique].
     */
    val ownerPhone = varchar("owner_phone", 20).nullable().index()
    /**
     * Почта владельца — то, чем стал [ownerPhone] после переезда с Telegram.
     * По ней приходит код входа в кабинет; телефон остаётся для связи.
     *
     * Не уникальна: у филиалов одного владельца почта общая, и при входе
     * по ней филиал выбирается его кодом. Уникальность снимает
     * [dropOwnerEmailUnique].
     */
    val ownerEmail = varchar("owner_email", 200).nullable().index()
    /**
     * Токен QR выдачи. Висит на кассе распечатанным, поэтому он не секрет
     * сам по себе: по нему нельзя ни войти в кабинет, ни узнать заказы —
     * только закрыть свой собственный заказ в этом заведении. Утёкший
     * токен перевыпускается, старый сразу перестаёт работать.
     */
    val pickupQrToken = varchar("pickup_qr_token", 32).nullable().uniqueIndex()
    /**
     * Куда переводить долю заведения: расчётный счёт его ИП или ТОО.
     *
     * Не телефон: перевод по номеру уходит физлицу, и в выписке заведения
     * он ничем не отличается от личного перевода — ни к договору его
     * привязать, ни в расходы поставить. Продаёт еду юрлицо, деньги
     * получает оно же.
     *
     * Без уникальности: одна сеть держит три точки как три заведения,
     * а счёт у них общий. Пусто — реквизитов нет, и перевод в панели
     * сделать не дадут: перечислить «куда-нибудь» нельзя.
     */
    val payoutIban = varchar("payout_iban", 34).nullable()
    /** БИК банка получателя: CASPKZKA, HSBKKZKX. */
    val payoutBic = varchar("payout_bic", 11).default("")
    /** БИН ТОО или ИИН предпринимателя, 12 цифр: банк сверяет его со счётом. */
    val payoutBin = varchar("payout_bin", 12).default("")
    /** Получатель, как он записан в банке: «ИП Асанов А.». */
    val payoutName = varchar("payout_name", 200).default("")
    val active = bool("active").default(true)
    val createdAt = timestamp("created_at")
    /** Отзыв токенов кабинета — см. [Users.sessionsRevokedAt]. */
    val sessionsRevokedAt = timestamp("sessions_revoked_at").nullable()

    override val primaryKey = PrimaryKey(id)
}

object Listings : LongIdTable("listings") {
    val merchantId = varchar("merchant_id", 36).references(Merchants.id)
    /**
     * Сюрприз-бокс или конкретная позиция. Со значением по умолчанию:
     * всё, что выставлено до появления колонки, — боксы.
     */
    val kind = enumerationByName("kind", 16, ListingKind::class).default(ListingKind.SURPRISE_BOX)
    /** Название позиции; у бокса пустое — см. [com.sarqyt.model.Listing.title]. */
    val title = varchar("title", 120).default("")
    /** Фото позиции; пусто — витрина берёт фото заведения. */
    val photoUrl = text("photo_url").default("")
    val description = text("description")
    val price = integer("price")
    val oldPrice = integer("old_price")
    val bagsTotal = integer("bags_total")
    val bagsLeft = integer("bags_left")
    val pickupFrom = timestamp("pickup_from")
    val pickupTo = timestamp("pickup_to")
    /**
     * Ночной перерыв внутри окна: вечером выдают до [pauseFrom], утром
     * снова с [pauseTo] и до [pickupTo]. null — окно сплошное.
     */
    val pauseFrom = timestamp("pause_from").nullable()
    val pauseTo = timestamp("pause_to").nullable()
    val active = bool("active").default(true)
    val createdAt = timestamp("created_at")

    val publicationKey = varchar("publication_key", 80).nullable()
    val publicationFingerprint = varchar("publication_fingerprint", 64).nullable()

    init {
        uniqueIndex(merchantId, publicationKey)
        index(false, merchantId)
        index(false, pickupFrom, pickupTo)
    }
}

object Orders : Table("orders") {
    val id = varchar("id", 24)
    val userId = varchar("user_id", 36).references(Users.id)
    val listingId = long("listing_id").references(Listings.id)
    val status = enumerationByName("status", 16, OrderStatus::class)
    val pickupCode = varchar("pickup_code", 8)
    /** Сколько всего заплатил покупатель: цена бокса плюс сервисный сбор. */
    val pricePaid = integer("price_paid")

    /**
     * Сервисный сбор, удержанный в этом заказе. Хранится в самом заказе,
     * а не берётся из настроек заведения: смена тарифа не должна задним
     * числом менять уже посчитанные выплаты.
     */
    val serviceFee = integer("service_fee").default(0)
    val savedMoney = integer("saved_money")
    val savedCo2Kg = float("saved_co2_kg").default(0f)
    val createdAt = timestamp("created_at")
    val closedAt = timestamp("closed_at").nullable()

    /**
     * Перевод, которым доля заведения по этому заказу уже отдана.
     *
     * null — деньги покупателя лежат у нас и ждут ближайшего вечернего
     * перевода. Отметка стоит в самом заказе, а не выводится из дат:
     * «всё, что закрыто до вчера, оплачено» ломается на первом же заказе,
     * закрытом задним числом, и заведение недосчитывается денег молча.
     */
    val payoutId = varchar("payout_id", 24).nullable()

    override val primaryKey = PrimaryKey(id)

    init {
        index(false, userId)
        index(false, listingId)
        // Код выдачи ищется при подтверждении в кабинете заведения.
        index(false, pickupCode)
        // «Что ещё не перечислено» — запрос вечернего перевода, и без
        // индекса это скан всей истории заказов на каждое заведение.
        index(false, payoutId)
    }
}

/**
 * Отзывы покупателей о заведениях.
 *
 * Ключ права на отзыв — заказ: он доказывает, что человек приходил и
 * забрал еду. Поэтому `order_id` уникален — одна оценка за один визит,
 * а не сколько угодно с одного аккаунта.
 *
 * Имя автора здесь не лежит: оно берётся из [Users] при чтении. Так у
 * удалённого аккаунта отзыв остаётся (заведение не должно терять оценку
 * оттого, что покупатель ушёл), но подписан уже не именем человека.
 */
object Reviews : Table("reviews") {
    val id = varchar("id", 24)
    val merchantId = varchar("merchant_id", 36).references(Merchants.id)
    val orderId = varchar("order_id", 24).references(Orders.id).uniqueIndex()
    val userId = varchar("user_id", 36).references(Users.id)
    /** Оценка 1..5; диапазон проверяет сервис, а не БД — H2 и Postgres по-разному. */
    val rating = integer("rating")
    val text = text("text").default("")
    val imageUrl = text("image_url").default("")
    val merchantReply = text("merchant_reply").default("")
    val repliedAt = timestamp("replied_at").nullable()
    val reportCount = integer("report_count").default(0)
    val hidden = bool("hidden").default(false)
    val createdAt = timestamp("created_at")

    override val primaryKey = PrimaryKey(id)

    init {
        // Список отзывов заведения — самый частый запрос: он открывается
        // из карточки бокса на витрине.
        index(false, merchantId)
        index(false, userId)
    }
}

/** Одна жалоба пользователя на отзыв; составной ключ не даёт накручивать счётчик. */
object ReviewReports : Table("review_reports") {
    val reviewId = varchar("review_id", 24).references(Reviews.id)
    val userId = varchar("user_id", 36).references(Users.id)
    val createdAt = timestamp("created_at")
    override val primaryKey = PrimaryKey(reviewId, userId)
}

/**
 * Переписка покупателя с поддержкой — одна на аккаунт.
 *
 * Тред на каждый вопрос завести было бы честнее «по-тикетному», но
 * человек пишет в поддержку, а не заводит обращение: ему нужен один
 * разговор, а нам — одна очередь. Строка появляется от первого сообщения,
 * а не от открытия экрана.
 */
object SupportTickets : Table("support_tickets") {
    val id = varchar("id", 24)
    val userId = varchar("user_id", 36).references(Users.id).uniqueIndex()
    val status = enumerationByName("status", 16, SupportTicketStatus::class)
    val createdAt = timestamp("created_at")
    /** Момент последней реплики любой из сторон: по нему строится очередь. */
    val lastMessageAt = timestamp("last_message_at")
    /** Кто написал последним. Написал покупатель — ждут нас. */
    val lastMessageFrom = enumerationByName("last_message_from", 16, SupportAuthor::class)
    /**
     * До какого момента человек прочитал ответы поддержки. Отметка живёт
     * на переписке, а не на сообщении: чат открывают с двух устройств.
     */
    val userReadAt = timestamp("user_read_at").nullable()
    /** То же со стороны панели — чтобы «ждут ответа» не путалось с «не открывали». */
    val adminReadAt = timestamp("admin_read_at").nullable()

    override val primaryKey = PrimaryKey(id)

    init {
        // Очередь поддержки — единственная выборка по этой таблице.
        index(false, lastMessageAt)
    }
}

/** Одна реплика в переписке. Правкам и удалению не подлежит: это разговор. */
object SupportMessages : LongIdTable("support_messages") {
    val ticketId = varchar("ticket_id", 24).references(SupportTickets.id)
    val author = enumerationByName("author", 16, SupportAuthor::class)
    val text = text("text")
    val createdAt = timestamp("created_at")

    init {
        index(false, ticketId, createdAt)
    }
}

object Payments : Table("payments") {
    val id = varchar("id", 36)
    val userId = varchar("user_id", 36).references(Users.id)
    val listingId = long("listing_id").references(Listings.id)
    val amount = integer("amount")
    val serviceFee = integer("service_fee").nullable()

    /**
     * Валюта суммы. Хранится в платеже, а не подразумевается: вебхук
     * обязан сверять её с приходящей от провайдера, иначе «1550» в другой
     * валюте закроет заказ на 1550 ₸.
     */
    val currency = varchar("currency", 3).default(KZT)

    val status = enumerationByName("status", 16, PaymentStatus::class)

    /** Кто проводит платёж. Появился вместе со вторым режимом оплаты. */
    val provider = enumerationByName("provider", 16, PaymentProvider::class)
        .default(PaymentProvider.KASPI)

    /**
     * Идентификатор платежа на стороне провайдера.
     *
     * Раньше колонка называлась `kaspi_payment_id` — переименована
     * миграцией в [com.sarqyt.server.db.migratePaymentColumns], потому что
     * провайдер больше не один.
     *
     * Уникальность — пара с [provider], а не одно поле: два провайдера
     * вправе выдать одинаковый номер, и глобальный уникальный индекс
     * отверг бы честный платёж.
     */
    val providerPaymentId = varchar("provider_payment_id", 100).nullable()

    /**
     * Ключ идемпотентности запроса на создание платежа.
     *
     * Нужен для повторов на нестабильной сети: приложение шлёт один и тот
     * же ключ при ретрае, и сервер отдаёт уже созданный платёж вместо
     * второго резерва того же бокса.
     */
    val idempotencyKey = varchar("idempotency_key", 80).nullable().uniqueIndex()

    /**
     * Ссылка на оплату, выданная провайдером.
     *
     * Хранится, а не пересоздаётся на каждый запрос статуса: у QR-оплаты
     * создание ссылки — это платёжная операция на стороне шлюза, и повтор
     * запроса с плохой сети плодил бы новые QR на один и тот же бокс,
     * попутно съедая лимит платежей по тарифу.
     */
    val checkoutUrl = varchar("checkout_url", 300).nullable()

    /**
     * Когда истекает резерв бокса под этим платежом.
     *
     * Появился вместе с QR: срок назначает Kaspi, а не мы, и он не обязан
     * совпадать с нашей константой. Пусто — провайдер срока не назвал,
     * тогда действует общий для режима (см. `OrderService`).
     */
    val expiresAt = timestamp("expires_at").nullable()

    val orderId = varchar("order_id", 24).nullable()
    val createdAt = timestamp("created_at")

    /** Момент подтверждения оплаты провайдером — то же, что `paid_at`. */
    val confirmedAt = timestamp("confirmed_at").nullable()

    /**
     * Когда деньги действительно вернулись покупателю.
     *
     * Статус [PaymentStatus.REFUNDED] ставится в момент отмены заказа, но
     * означает он «подлежит возврату», а не «возвращено»: возврат по
     * Kaspi QR делает человек руками в приложении, шлюз этого за нас не
     * умеет. Пока здесь пусто — покупатель денег не получил, и платёж
     * висит в очереди возвратов.
     */
    val refundedAt = timestamp("refunded_at").nullable()

    /** Чем возврат подтверждается: номер операции в Kaspi, если вписан. */
    val refundNote = varchar("refund_note", 200).default("")

    /**
     * Когда о возврате сообщили в Telegram.
     *
     * Отметка нужна именно в базе, а не в памяти процесса: бот опрашивает
     * очередь каждую минуту, и после передеплоя он иначе прислал бы
     * заново весь список вчерашних возвратов.
     */
    val refundNotifiedAt = timestamp("refund_notified_at").nullable()

    override val primaryKey = PrimaryKey(id)

    init {
        // Повторный вебхук по тому же платежу провайдера обязан упереться
        // в базу, а не в проверку в коде: между SELECT и UPDATE помещается
        // второй запрос, и тогда один платёж закрывает два заказа.
        uniqueIndex("payments_provider_payment_uq", provider, providerPaymentId)
        // Заказ по платежу ищется на каждом опросе статуса из приложения.
        index(false, orderId)
        // «Сколько у пользователя незакрытых платежей» — горячий путь
        // лимита на резерв боксов.
        index(false, userId, status)
        // Фоновый возврат боксов ходит по незакрытым платежам с истёкшим
        // сроком; без индекса это скан всей истории платежей раз в минуту.
        index(false, status, expiresAt)
        // Очередь возвратов: та же причина — бот ходит по ней по расписанию.
        index(false, status, refundedAt)
    }
}

/**
 * Переводы заведениям.
 *
 * Деньги покупателя приходят на наш счёт целиком — и цена бокса, и цена
 * за сервис, — поэтому долю заведения мы отправляем ему сами, вечером,
 * одним переводом за день. Строка здесь и есть этот перевод: она
 * появляется в момент, когда деньги ушли, и накрывает собой те заказы,
 * которые до неё оставались неоплаченными.
 *
 * Суммы хранятся, а не пересчитываются по заказам: тариф меняется,
 * а перевод, который уже ушёл в Kaspi, — нет. Пересчёт задним числом
 * означал бы, что вчерашняя выписка перестаёт сходиться с историей.
 */
object Payouts : Table("payouts") {
    val id = varchar("id", 24)
    val merchantId = varchar("merchant_id", 36).references(Merchants.id)
    /** Сколько ушло заведению, ₸: цены боксов без цены за сервис. */
    val amount = integer("amount")
    /** Сколько заказов закрыл этот перевод. */
    val orders = integer("orders")
    /**
     * Наша доля по тем же заказам. Она не удерживается из перевода —
     * покупатель заплатил её сверх цены бокса, — но в строке нужна:
     * иначе по истории не сойтись с тем, что пришло на счёт.
     */
    val commission = integer("commission")
    /** Счёт, на который ушли деньги, — каким он был в тот вечер. */
    val destination = varchar("destination", 34).default("")
    /** Получатель на тот же момент: по нему узнают строку в выписке. */
    val destinationName = varchar("destination_name", 200).default("")
    /**
     * БИК и БИН получателя — тоже копией, как и счёт: реестр уходит
     * в банк тем, каким его собрали, и переехавшее назавтра заведение
     * не должно менять уже подписанный файл.
     */
    val destinationBic = varchar("destination_bic", 11).default("")
    val destinationBin = varchar("destination_bin", 12).default("")
    /** Пометка человека: номер операции в выписке, если он её вписал. */
    val note = varchar("note", 200).default("")
    /**
     * Где перевод сейчас. Значение по умолчанию — «сошёлся с выпиской»:
     * колонка появилась позже самих переводов, и всё, что было до неё,
     * отмечалось человеком уже после отправки денег. Новые строки пишут
     * состояние явно, поэтому на них умолчание не действует.
     */
    val status = varchar("status", 16).default(PayoutStatus.SETTLED.name)
    /**
     * Реестр, которым перевод ушёл в банк: по нему строки собираются
     * в один файл и одной подписью уходят. Пусто у переводов, сделанных
     * поштучно.
     */
    val batchId = varchar("batch_id", 24).default("")
    /**
     * Момент появления строки: для реестра это вечер, когда его собрали,
     * а не когда деньги дошли. Прежнее имя оставлено намеренно — по нему
     * сортируется история и в панели, и в кабинете заведения.
     */
    val paidAt = timestamp("paid_at")
    /** Когда перевод нашёлся в выписке. Пусто — ещё не сверяли. */
    val settledAt = timestamp("settled_at").nullable()

    override val primaryKey = PrimaryKey(id)

    init {
        index(false, merchantId)
        index(false, batchId)
    }
}

/**
 * Договоры присоединения, которые заведения подписывают ЭЦП.
 *
 * Документ лежит в базе, а не на диске рядом с фотографиями: фотографию
 * потерять не страшно, а договор — это то, чем доказывают отношения
 * сторон. База уезжает в бэкап целиком (см. deploy/backup.sh), том
 * с картинками — нет.
 *
 * Хранятся ровно те байты, которые подписаны, и сама CMS-подпись. Не
 * «отметка о подписании», а криптография: отметку ставит наш же код,
 * и в споре она стоит ровно столько же, сколько наше слово. Пересобрать
 * PDF заново нельзя — даже посимвольно одинаковый файл соберётся с другой
 * датой создания внутри и перестанет сходиться с подписью.
 */
object Contracts : Table("contracts") {
    val id = varchar("id", 24)
    val merchantId = varchar("merchant_id", 36).references(Merchants.id)
    /** Номер договора: он же в письме, в акте и в переписке с бухгалтерией. */
    val number = varchar("number", 32).uniqueIndex()
    /** Редакция шаблона. Правки юриста дают новую, подписанные остаются прежними. */
    val templateVersion = varchar("template_version", 20)
    val status = enumerationByName("status", 16, ContractStatus::class)
    /** PDF, который партнёр видит и подписывает. */
    val document = binary("document")
    /** SHA-256 документа: по нему сверяют скачанный файл и содержимое подписи. */
    val documentHash = varchar("document_hash", 64)
    /** CMS-подпись из NCALayer целиком, вместе с сертификатом подписанта. */
    val signature = binary("signature").nullable()
    val signedAt = timestamp("signed_at").nullable()
    /** ФИО или название из сертификата — не из формы: форму заполняет кто угодно. */
    val signerName = varchar("signer_name", 200).default("")
    /** ИИН физлица из сертификата. */
    val signerIin = varchar("signer_iin", 12).default("")
    /** БИН организации из сертификата; у ИП с личным ключом пусто. */
    val signerBin = varchar("signer_bin", 12).default("")
    /** Сертификат подписанта в PEM: подпись проверяют и через десять лет. */
    val signerCert = text("signer_cert").default("")
    /** Дошла ли цепочка сертификатов до корня НУЦ РК. */
    val chainVerified = bool("chain_verified").default(false)
    /** С какого адреса пришла подпись — как и у заявки, для разбора спорных случаев. */
    val signedIp = varchar("signed_ip", 45).default("")
    val sigexDocumentId = varchar("sigex_document_id", 100).default("")
    val sigexSignId = integer("sigex_sign_id").nullable()
    val sigexEvidence = text("sigex_evidence").default("")
    val createdAt = timestamp("created_at")

    override val primaryKey = PrimaryKey(id)

    init {
        index(false, merchantId)
    }
}

/**
 * Начатые подписания договора с телефона.
 *
 * eGov mobile приходит к нам сам и без всякого нашего токена: он знает
 * только адрес, который человек показал ему QR-кодом. Значит, этот адрес
 * и есть единственный секрет — отсюда случайный токен, короткий срок
 * жизни и одноразовость. Утёкшая ссылка в худшем случае показывает чужой
 * договор до конца этих минут; подписать по ней нельзя ничего, кроме
 * того самого договора, и то один раз.
 *
 * Лежит в базе, а не в памяти: между показом QR и подписью человек
 * успевает сходить за телефоном, а мы — передеплоиться.
 */
object SignSessions : Table("sign_sessions") {
    /** Он же в адресе, который читает eGov mobile. */
    val token = varchar("token", 64)
    val contractId = varchar("contract_id", 24).references(Contracts.id)
    val status = enumerationByName("status", 16, MobileSignStatus::class)
    /** Почему подпись не принята — тем же текстом, что увидит человек. */
    val error = varchar("error", 300).default("")
    val createdAt = timestamp("created_at")
    val expiresAt = timestamp("expires_at")

    /** SIGEX procedure URLs stay on the server and survive a restart. */
    val sigexDataUrl = text("sigex_data_url").nullable()
    val sigexSignUrl = text("sigex_sign_url").nullable()

    override val primaryKey = PrimaryKey(token)

    init {
        index(false, contractId)
    }
}

object MerchantPushTokens : Table("merchant_push_tokens") {
    val merchantId = varchar("merchant_id", 36).references(Merchants.id)
    val token = varchar("token", 255).uniqueIndex()
    val platform = varchar("platform", 10)
    val createdAt = timestamp("created_at")
    /** Session that last registered this device; nullable for old registrations. */
    val sessionId = varchar("session_id", 36).nullable()
    override val primaryKey = PrimaryKey(merchantId, token)
}

object PushCampaigns : Table("push_campaigns") {
    val id = varchar("id", 36)
    val title = varchar("title", 100)
    val body = varchar("body", 1000)
    val audience = enumerationByName("audience", 16, com.sarqyt.api.PushAudience::class)
    val status = enumerationByName("status", 16, com.sarqyt.api.PushCampaignStatus::class)
    val createdAt = timestamp("created_at")
    val recipients = text("recipients")
    val devices = integer("devices")
    val accepted = integer("accepted").default(0)
    val failed = integer("failed").default(0)
    val skipped = integer("skipped").default(0)
    override val primaryKey = PrimaryKey(id)
}

object PushTokens : Table("push_tokens") {
    val userId = varchar("user_id", 36).references(Users.id)
    // varchar, а не text: поле входит в первичный ключ, а text в PK
    // не индексируется одинаково в PostgreSQL и H2.
    val token = varchar("token", 255)
    val platform = varchar("platform", 10).default("android")
    val createdAt = timestamp("created_at")
    /** Session that last registered this device; nullable for old registrations. */
    val sessionId = varchar("session_id", 36).nullable()

    override val primaryKey = PrimaryKey(userId, token)
}

/**
 * Какие пуши о новых боксах уже ушли человеку.
 *
 * Нужна для двух ограничений: не больше двух таких пушей в день и не
 * чаще одного про одно заведение за несколько часов. Без них пекарня,
 * выставившая пять позиций подряд, отправила бы пять уведомлений.
 */
object PushDeliveries : LongIdTable("push_deliveries") {
    val userId = varchar("user_id", 36).references(Users.id)
    val merchantId = varchar("merchant_id", 36)
    val listingId = long("listing_id")
    val sentAt = timestamp("sent_at")

    init {
        index(false, userId, sentAt)
    }
}

/**
 * IP, отбитые из админки.
 *
 * Лежат в базе, а не только в памяти: перезапуск контейнера не должен
 * снимать бан — иначе достаточно дождаться передеплоя. Проверка идёт
 * по кэшу в памяти, база тут — хранилище, а не горячий путь.
 */
object BannedIps : Table("banned_ips") {
    val ip = varchar("ip", 45)
    val reason = varchar("reason", 200).default("")
    val bannedAt = timestamp("banned_at")
    /** null — бессрочно. */
    val until = timestamp("until").nullable()

    override val primaryKey = PrimaryKey(ip)
}

/**
 * Заявки заведений на подключение.
 *
 * Форма на partner.sarqytapp.com отправляла их в `POST /partner/apply`,
 * которого на сервере не существовало: заведение заполняло анкету,
 * получало 404 и уходило. Заявки просто терялись.
 */
object PartnerApplications : Table("partner_applications") {
    val id = varchar("id", 24)
    val name = varchar("name", 150)
    /** Категории через запятую: их читает человек, а не выборка по ним. */
    val categories = varchar("categories", 200)
    val city = varchar("city", 50)
    val address = text("address")
    val contactName = varchar("contact_name", 100)
    /** Почта владельца — по ней он потом войдёт в кабинет. */
    val email = varchar("email", 200).default("")
    val phone = varchar("phone", 20)
    val bin = varchar("bin", 20).default("")
    val comment = text("comment")
    val status = enumerationByName("status", 16, ApplicationStatus::class)
    val createdAt = timestamp("created_at")
    /** Адрес отправителя: по нему видно, что двести заявок пришли с одного места. */
    val createdIp = varchar("created_ip", 45).default("")

    override val primaryKey = PrimaryKey(id)

    init {
        index(false, phone)
    }
}

/**
 * Мелкое состояние сервера, которое должно пережить перезапуск.
 *
 * Первый жилец — момент отзыва админских сессий. Он лежал в памяти
 * процесса, и передеплой воскрешал отозванные токены до конца их срока
 * (до восьми часов) — ровно в сценарии «токен утёк, срочно жму выход».
 */
object ServerState : Table("server_state") {
    val key = varchar("key", 64)
    val value = varchar("value", 128)

    override val primaryKey = PrimaryKey(key)

    /** Ключ момента отзыва админских сессий. */
    const val ADMIN_REVOKED_AT = "admin_sessions_revoked_at"

    /** Последний принятый шаг TOTP админки: один код — один вход. */
    const val ADMIN_TOTP_LAST_STEP = "admin_totp_last_step"

    /** Пост об обновлении уже заводился: удалённый не воскресает. */
    const val NEWS_LAUNCH_SEEDED = "news_launch_seeded"
}

/** «Новости Sarqyt»: посты ленты на главной приложения. */
object NewsPosts : Table("news_posts") {
    val id = varchar("id", 80)
    val title = varchar("title", 120)
    val body = text("body")
    val imageUrl = text("image_url").default("")
    val published = bool("published").default(true)
    /** Секунды с эпохи. */
    val publishedAt = long("published_at")
    override val primaryKey = PrimaryKey(id)
}

/**
 * «Скоро в Sarqyt»: заведения, с которыми договорились, но боксов
 * у них ещё нет.
 *
 * Раньше список был зашит в код приложения, и это стоило релиза каждый
 * раз, когда договорённость менялась. Здесь его правит тот, кто
 * договаривается, и покупатели видят изменение в тот же день.
 */
object ComingSoonVenues : Table("coming_soon_venues") {
    val id = varchar("id", 80)
    val name = varchar("name", 200)
    val city = varchar("city", 80)
    val address = varchar("address", 300)
    val lat = double("lat")
    val lng = double("lng")
    val category = varchar("category", 40).default("COFFEE")
    /** Ключ логотипа в ресурсах приложения; пусто — рисуем монограмму. */
    val logo = varchar("logo", 80).nullable()
    val published = bool("published").default(true)
    val sortOrder = integer("sort_order").default(0)
    override val primaryKey = PrimaryKey(id)
}

/**
 * Живые сессии пользователя — по одной на устройство.
 *
 * До неё отзыв был только оптовым: `sessions_revoked_at` в [Users] гасит
 * разом все токены, выданные раньше. То есть человек, потерявший телефон,
 * обязан был выйти и на планшете, и на сайте, а увидеть «где я вошёл»
 * не мог вовсе. Здесь каждая сессия — своя строка, и её можно погасить
 * поимённо.
 *
 * Оптовый отзыв никуда не делся и остаётся вторым рубежом: он работает
 * даже для токенов, выданных до появления этой таблицы, — у них нет
 * `device_id`, и сопоставить их со строкой нечем.
 */
object Sessions : Table("sessions") {
    /** Совпадает с claim `did` в JWT: генерируется сервером при выдаче. */
    val id = varchar("id", 36)
    val subjectType = varchar("subject_type", 16)
    val subjectId = varchar("subject_id", 36)
    /**
     * Что за устройство — «iPhone 14», «Chrome на macOS».
     *
     * Присылает клиент, поэтому строка непроверяемая: показывается человеку
     * как подсказка «это точно моё?», но решение об отзыве принимается
     * по времени и последней активности, а не по этому полю. Обрезается
     * при записи — длина здесь не защита, а страховка.
     */
    val deviceName = varchar("device_name", 100).default("")
    val platform = varchar("platform", 16).default("")
    val issuedAt = timestamp("issued_at")
    val lastSeenAt = timestamp("last_seen_at")
    /** Проставлен — сессия погашена, токен с этим `did` больше не примут. */
    val revokedAt = timestamp("revoked_at").nullable()
    /**
     * Устройство сообщило о признаках root/jailbreak в момент выдачи.
     *
     * Ничего не блокирует: это метка для журнала и панели. Клиентские
     * эвристики обходятся Magisk-модулями за минуты, и отказывать по ним
     * во входе значило бы ловить владельцев кастомных прошивок вместо
     * злоумышленников.
     */
    val deviceSuspect = bool("device_suspect").default(false)

    override val primaryKey = PrimaryKey(id)

    init {
        // «Все сессии этого человека» — единственный горячий запрос.
        index(false, subjectType, subjectId)
    }
}

/** Durable Telegram queue; each configured chat has its own delivery state. */
object TelegramAlerts : LongIdTable("telegram_alerts") {
    val event = varchar("event", 100)
    val chatId = long("chat_id")
    val message = text("message")
    val createdAt = timestamp("created_at")
    val sentAt = timestamp("sent_at").nullable()
    init { uniqueIndex(event, chatId) }
}

/**
 * Замеры соцсетей: по строке на сеть и дату.
 *
 * Цифры вводятся руками в панели. Хранится именно история, а не одно
 * последнее число: подписчики интересны не сами по себе, а тем, как
 * быстро их становится больше, и без вчерашнего значения сегодняшнее
 * ничего не значит.
 *
 * Дата — строкой YYYY-MM-DD, а не типом даты: она приходит с клиента,
 * сравнивается и сортируется как текст одинаково в H2 и в Postgres,
 * и часовых поясов у дня замера нет.
 */
object SocialSnapshots : Table("social_snapshots") {
    val network = varchar("network", 16)
    val takenOn = varchar("taken_on", 10)
    val followers = integer("followers").default(0)
    /** Охват за период между замерами: сколько человек нас увидели. */
    val reach = integer("reach").default(0)
    val views = integer("views").default(0)
    val posts = integer("posts").default(0)
    /** Заметка для себя: что выложили, что выстрелило. */
    val note = varchar("note", 300).default("")

    // Один замер на сеть в день: ввели второй раз — переписали первый.
    override val primaryKey = PrimaryKey(network, takenOn)
}

/** Владельца записываем при загрузке: публичная ссылка не доказывает владение фото. */
object ReviewUploads : Table("review_uploads") {
    val fileName = varchar("file_name", 80)
    val userId = varchar("user_id", 64).index()
    override val primaryKey = PrimaryKey(fileName)
}

/** Payload is versioned by the shared serializable SavedPosition contract. */
object SavedPositions : Table("saved_positions") {
    val merchantId = reference("merchant_id", Merchants.id)
    val positionId = varchar("position_id", 80)
    val payload = text("payload")
    override val primaryKey = PrimaryKey(merchantId, positionId)
}

val ALL_TABLES = arrayOf(
    SavedPositions,
    ReviewUploads,
    TelegramAlerts,
    Users, AuthCodes, LoginCodes, Merchants, Listings, Orders, Reviews, ReviewReports, Payments, Payouts, Contracts, SignSessions,
    MerchantPushTokens, PushCampaigns, PushTokens, PushDeliveries, BannedIps, PartnerApplications, ServerState, Sessions,
    ReferralCodes, ReferralClicks, ComingSoonVenues, SocialSnapshots, NewsPosts,
    SupportTickets, SupportMessages,
)
