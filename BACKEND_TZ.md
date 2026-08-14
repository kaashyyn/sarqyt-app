# Техническое задание: Backend Sarqyt App

> Составлено на основе анализа текущего клиента (Android/KMM), `CHANGELOG.md` (roadmap) и UI-артефактов,
> зашитых в интерфейс («GCP · PostgreSQL», «Оплатить через Kaspi»). Бэкенда в репозитории **нет** —
> весь функционал сейчас на `MockListingRepository` (`shared/src/commonMain/kotlin/com/sarqyt/repository/ListingRepository.kt`).
> Это ТЗ описывает, что нужно построить с нуля.

---

## 1. Что такое Sarqyt App

Sarqyt App — мобильное приложение (Android, KMM-архитектура) по модели **Too Good To Go**: заведения
(кафе, пекарни, фастфуд) выкладывают «сюрприз-пакеты» с невостребованной едой конца дня по сниженной
цене, пользователь бронирует и оплачивает пакет, забирает его в заведении в указанный временной слот.

Есть эко-мотив (счётчик сэкономленных денег и CO₂).

Целевые города (из релизных заметок): Алматы, Астана, Шымкент, Караганда.

### 1.1 Текущее состояние клиента

| Экран | Файл | Статус |
|---|---|---|
| Витрина (лента пакетов) | `FeedScreen.kt` | UI готов, данные — моки |
| Карта заведений | `MapScreen.kt` | UI готов, данные — моки |
| Детали заведения | `DetailBottomSheet.kt` | UI готов |
| Оформление заказа / оплата | `PaymentBottomSheet.kt` | UI готов, **оплата — фейковая кнопка**, никакого реального Kaspi-флоу нет |
| Мои заказы («билеты») | `OrdersScreen.kt` | UI готов, данные из локального state, не персистентны |
| Auth / онбординг (имя, пол, возраст) | упоминается в `CHANGELOG.md` (v1.0.0-beta) | экран существует в проекте, но подключения к бэкенду нет — `userId = "usr_demo_001"` хардкожен в `SarqytViewModel.placeOrder()` |
| Тёмная тема | `Theme.kt` | Готово, чисто клиентское |

**Ключевой файл-контракт с бэкендом:** `shared/src/commonMain/kotlin/com/sarqyt/repository/ListingRepository.kt`
— интерфейс `ListingRepository` с комментарием `// Mock implementation — replace with real Ktor HTTP client
calls to GCP Cloud Run`. Это прямое указание на целевой стек.

**Модели данных (уже определены в shared-модуле, менять с осторожностью — на них завязан клиент):**

```kotlin
// model/Listing.kt
data class Listing(
    val id: Int, val name: String, val category: Category,
    val lat: Double, val lng: Double, val bagsLeft: Int,
    val price: Int, val oldPrice: Int, val pickupTime: String,
    val address: String, val description: String,
    val imageUrl: String, val rating: Float = 4.8f
)
enum class Category(val displayName: String, val icon: String) {
    ALL("Все", "compass"), BAKERY("Выпечка", "croissant"),
    CAFE("Кафе & Еда", "utensils"), FASTFOOD("Фастфуд", "pizza")
}

// model/Order.kt
data class Order(
    val id: String, val listing: Listing, val date: String,
    val status: OrderStatus = OrderStatus.ACTIVE
)
enum class OrderStatus { ACTIVE, PICKED_UP, CANCELLED }
```

---

## 2. Целевой стек бэкенда

Стек частично продиктован самим кодом клиента (комментарии/лейблы UI), частично — стандартный выбор
для KMM-проекта, чтобы делиться DTO-моделями между клиентом и сервером.

| Слой | Технология | Обоснование |
|---|---|---|
| Runtime | **Kotlin + Ktor Server** | Позволяет напрямую переиспользовать `shared` Kotlin-модуль (модели `Listing`, `Order`, `Category`) без дублирования DTO на другом языке |
| Хостинг | **GCP Cloud Run** | Зашито в комментарии `ListingRepository.kt`; serverless, дешёво при низкой нагрузке на старте |
| БД | **PostgreSQL** (Cloud SQL) | Зашито в UI-лейблах («GCP · PostgreSQL», «Транзакция через GCP · PostgreSQL · SSL») |
| ORM/DB-клиент | Exposed или jOOQ, либо простой JDBC + Flyway/Liquibase для миграций | На усмотрение бэкендера |
| Авторизация | JWT (HS256/RS256) | Клиенту нужен bearer-токен с `user_id` в payload |
| Платежи | **Kaspi Pay** (Kaspi.kz Pay API / QR-эквайринг) | Кнопка «Оплатить через Kaspi» уже в UI; требуется реальная интеграция взамен фейковой |
| Push | **FCM (Firebase Cloud Messaging)** | Явно указано в roadmap v1.4.0 |
| Файлы/сертификаты | **GCS (Cloud Storage)** | Roadmap v1.3.0: «Генерация на сервере (Cloud Run) и отдача через Storage» |
| CI/CD | GitHub Actions (уже есть для Android — `android-ci.yml`, `android-release.yml`) | Добавить аналогичный workflow для backend-сервиса (build → deploy на Cloud Run) |

Если Ktor неприемлем для бэкендера — допустима альтернатива (FastAPI/NestJS), но тогда придётся
вручную дублировать DTO-контракты в `shared`-модуле и следить за их синхронизацией. Это отдельное
решение, которое нужно согласовать до старта работ.

---

## 3. Модель данных (PostgreSQL DDL, черновик)

```sql
-- Пользователи
CREATE TABLE users (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    phone         VARCHAR(20) UNIQUE NOT NULL,          -- Казахстан: +7XXXXXXXXXX
    name          VARCHAR(100),
    gender        VARCHAR(10),                          -- онбординг: male/female/other
    age           SMALLINT,
    city          VARCHAR(50),                          -- Алматы/Астана/Шымкент/Караганда
    password_hash TEXT,                                  -- если есть email/password флоу
    provider      VARCHAR(20),                           -- 'phone' | 'google' | 'apple' | null
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_seen_at  TIMESTAMPTZ
);

-- Заведения (мерчанты)
CREATE TABLE merchants (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name        VARCHAR(150) NOT NULL,
    category    VARCHAR(20) NOT NULL,        -- BAKERY | CAFE | FASTFOOD (см. enum Category)
    city        VARCHAR(50) NOT NULL,
    lat         DOUBLE PRECISION NOT NULL,
    lng         DOUBLE PRECISION NOT NULL,
    address     TEXT NOT NULL,
    rating      REAL NOT NULL DEFAULT 4.8,
    active      BOOLEAN NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Пакеты ("сюрприз-боксы") — Listing на клиенте
CREATE TABLE listings (
    id              BIGSERIAL PRIMARY KEY,
    merchant_id     UUID NOT NULL REFERENCES merchants(id),
    description     TEXT NOT NULL,
    image_url       TEXT NOT NULL,
    price           INTEGER NOT NULL,          -- тенге, единицы (не копейки — так на клиенте)
    old_price       INTEGER NOT NULL,
    bags_total      INTEGER NOT NULL,
    bags_left       INTEGER NOT NULL,
    pickup_from     TIMESTAMPTZ NOT NULL,
    pickup_to       TIMESTAMPTZ NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (bags_left >= 0 AND bags_left <= bags_total)
);
CREATE INDEX idx_listings_merchant ON listings(merchant_id);
CREATE INDEX idx_listings_pickup ON listings(pickup_from, pickup_to);

-- Заказы
CREATE TABLE orders (
    id              VARCHAR(20) PRIMARY KEY,      -- формат "SQ-XXXXX" как в MockListingRepository
    user_id         UUID NOT NULL REFERENCES users(id),
    listing_id      BIGINT NOT NULL REFERENCES listings(id),
    status          VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',  -- ACTIVE | PICKED_UP | CANCELLED
    price_paid      INTEGER NOT NULL,
    saved_amount    INTEGER NOT NULL,             -- old_price - price на момент заказа
    saved_co2_kg    REAL NOT NULL DEFAULT 2.5,    -- текущая клиентская эвристика: +2.5кг за заказ
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    picked_up_at    TIMESTAMPTZ,
    cancelled_at    TIMESTAMPTZ
);
CREATE INDEX idx_orders_user ON orders(user_id, created_at DESC);

-- Платежи (Kaspi Pay)
CREATE TABLE payments (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id            VARCHAR(20) NOT NULL REFERENCES orders(id),
    amount              INTEGER NOT NULL,
    kaspi_payment_id    VARCHAR(100),           -- внешний ID от Kaspi
    status              VARCHAR(20) NOT NULL DEFAULT 'PENDING', -- PENDING|PROCESSING|SUCCESS|FAILED|REFUNDED
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    confirmed_at        TIMESTAMPTZ
);

-- Push-токены (FCM)
CREATE TABLE push_tokens (
    user_id     UUID NOT NULL REFERENCES users(id),
    fcm_token   TEXT NOT NULL,
    platform    VARCHAR(10) NOT NULL DEFAULT 'android',
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, fcm_token)
);

-- Эко-сертификаты (roadmap v1.3.0)
CREATE TABLE eco_certificates (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         UUID NOT NULL REFERENCES users(id),
    saved_money     INTEGER NOT NULL,
    saved_co2_kg    REAL NOT NULL,
    file_url        TEXT,               -- GCS URL после генерации
    generated_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
```

**Примечание по `bags_left`:** уменьшение должно идти атомарно
(`UPDATE listings SET bags_left = bags_left - 1 WHERE id = $1 AND bags_left > 0`) внутри транзакции,
которая создаёт заказ — иначе гонка при одновременном бронировании последнего пакета несколькими
пользователями (это прямой аналог текущей проверки `if (listing.bagsLeft <= 0) error("LISTING_UNAVAILABLE")`
в `MockListingRepository`, но там она не атомарна и не потокобезопасна — в реальном бэкенде обязательно
на уровне БД).

---

## 4. API — обязательный набор эндпоинтов

Базовый путь предполагается `/api/v1/...`. Формат ошибок — единый JSON `{ "error": "CODE", "message": "..." }`.

### 4.1 Auth & онбординг

| Метод | Путь | Тело / параметры | Ответ | Примечание |
|---|---|---|---|---|
| POST | `/auth/register` | `{phone}` | `{ok}` | Отправка SMS-кода (Kazakhstan SMS provider — уточнить у продукта) |
| POST | `/auth/verify` | `{phone, code}` | `{token, user}` | Подтверждение кода → JWT |
| POST | `/auth/social` | `{provider, provider_token}` | `{token, user}` | Google/Apple, создаёт пользователя при первом входе |
| POST | `/auth/onboarding` | `{name, gender, age, city}` | `{ok, user}` | Заполнение анкеты после регистрации (см. CHANGELOG v1.0.0-beta) |
| GET | `/me` | — (Bearer) | `{id, name, phone, city, total_saved_money, total_saved_co2}` | |

### 4.2 Витрина / карта (заменяет `ListingRepository.getListings`)

| Метод | Путь | Параметры | Ответ |
|---|---|---|---|
| GET | `/listings` | `category` (ALL/BAKERY/CAFE/FASTFOOD), `city`, `lat`, `lng`, `radius_km?` | `Listing[]` — те же поля, что в модели клиента |
| GET | `/listings/{id}` | — | `Listing` (детальная карточка для `DetailBottomSheet`) |

Важно: сортировка/гео-фильтр должны быть готовы к росту количества заведений — не тащить все строки
и фильтровать в приложении, как сейчас в моке.

### 4.3 Заказы (заменяет `ListingRepository.createOrder`)

| Метод | Путь | Тело | Ответ | Бизнес-логика |
|---|---|---|---|---|
| POST | `/orders` | `{listing_id}` | `Order` | 1) Проверить `bags_left > 0`. 2) Инициировать платёж Kaspi (см. 4.4). 3) Только после подтверждения оплаты — атомарно списать `bags_left` и создать запись заказа со статусом `ACTIVE`. **Не создавать заказ до подтверждения оплаты** — в отличие от текущего мока, где заказ создаётся сразу |
| GET | `/orders` | — (Bearer) | `Order[]` | История заказов пользователя, для `OrdersScreen` |
| PATCH | `/orders/{id}/pickup` | — | `{ok}` | Заведение/пользователь отмечает "забрал" (QR-код на экране заказа — иконка `QrCode2` уже в `OrdersScreen.kt`, значит нужен QR-флоу подтверждения выдачи) |
| PATCH | `/orders/{id}/cancel` | — | `{ok}` | Возврат `bags_left`, инициация возврата средств если оплата прошла |

### 4.4 Платежи — Kaspi Pay

Сейчас кнопка «Оплатить через Kaspi» в `PaymentBottomSheet.kt` ничего не делает кроме вызова
`onPay` → `viewModel.placeOrder()`. Нужен реальный флоу:

| Метод | Путь | Тело | Ответ |
|---|---|---|---|
| POST | `/payments/kaspi/init` | `{order_id}` | `{payment_id, kaspi_deeplink_or_qr}` | Инициация платежа в Kaspi Pay, возврат диплинка/QR для открытия Kaspi-приложения |
| POST | `/payments/kaspi/webhook` | (от Kaspi, подпись проверяется) | `{ok}` | Webhook подтверждения оплаты — на этом шаге подтверждается заказ/подписка |
| GET | `/payments/{id}/status` | — | `{status}` | Поллинг статуса, пока клиент ждёт подтверждения от Kaspi |

**Требует уточнения у продукта/Kaspi:** точный протокол интеграции (Kaspi Pay для юрлиц требует
договор эквайринга и получение API-ключей от Kaspi Bank) — до этого можно реализовать в
sandbox/simulated режиме (флаг `PAYMENTS_SIMULATED=true`, эндпоинты ведут себя как настоящие, но
статус подтверждается сразу без реального похода в Kaspi), чтобы не блокировать разработку остального
бэкенда на получении договора с банком.


### 4.5 Push-уведомления

| Метод | Путь | Тело | Ответ |
|---|---|---|---|
| POST | `/push/register` | `{fcm_token}` | `{ok}` | Регистрация токена устройства |
| DELETE | `/push/unregister` | `{fcm_token}` | `{ok}` | При логауте |

### 4.6 Эко-сертификаты (roadmap v1.3.0)

| Метод | Путь | Ответ |
|---|---|---|
| POST | `/eco-certificate/generate` | `{file_url}` | Генерация PDF/PNG на сервере с именем, накопленным CO₂, датой; сохранение в GCS; запись в `eco_certificates` |
| GET | `/eco-certificate/latest` | `{file_url, saved_money, saved_co2_kg}` | Для кнопки "Поделиться" |

### 4.7 Мерчант-сторона (не в клиенте, но обязательна для работы маркетплейса)

Сейчас листинги существуют только как хардкод в моке. Кто-то должен их создавать — иначе после
запуска бэкенда витрина будет пустой. Нужен минимум:

- Внутренняя admin-панель или простой API (`POST/PUT/DELETE /admin/listings`, `/admin/merchants`)
  для менеджеров Sarqyt App, которые вручную заводят заведения и пакеты на первых порах (как это обычно
  делает Too Good To Go на старте — sales-команда заводит партнёров вручную).
- Долгосрочно: отдельный мерчант-кабинет (веб), но это отдельный проект, не часть Android-клиента.

---

## 5. Безопасность

- **JWT** — подпись HS256 с секретом в Secret Manager (не хардкодить); TTL разумный (например 30 дней,
  обновление по рефреш-токену — уточнить, нужен ли отдельный refresh flow).
- **SQL injection** — только параметризованные запросы / ORM, никогда не собирать SQL строкой из
  пользовательского ввода.
- **Kaspi webhook** — обязательно проверять подпись/источник запроса (webhook endpoint без проверки
  подписи — открытая дыра для фейковых подтверждений оплаты).
- **Идемпотентность платежей** — `kaspi_payment_id` уникален, повторный webhook по тому же ID не должен
  создавать второй заказ/начисление.
- **Rate limiting** на `/auth/*` (SMS-бомбинг — частая атака на телефон-based регистрацию в КЗ/СНГ).
- **PII** — телефон, имя, пол, возраст — персональные данные, соответствие законодательству РК о
  персональных данных (не хранить лишнее, шифрование at rest для БД в Cloud SQL — включено по
  умолчанию, но стоит проверить).

---

## 6. Соответствие клиентского контракта

Критично: клиентские DTO (`Listing`, `Order`, `Category`, `OrderStatus`) в `shared`-модуле уже
зафиксированы и используются в UI (`FeedScreen`, `DetailBottomSheet`, `OrdersScreen` и т.д.). Новый
`RealListingRepository` (замена `MockListingRepository`) должен возвращать JSON, десериализуемый в
эти же data-классы через `kotlinx.serialization` — то есть имена полей ответа API должны буквально
совпадать (`bagsLeft`, `oldPrice`, `pickupTime` и т.д.), либо на бэкенд-стороне нужно писать
собственные DTO с `@SerialName` мэппингом. Согласовать это до начала работы над эндпоинтами —
иначе интеграция клиента затянется на маппинг полей.

Технический долг, явно записанный в `CHANGELOG.md`, который бэкенд должен закрыть:
- «Заменить mock-репозиторий на реальный API-клиент в shared модуле» — то есть в `shared` появится
  `KtorListingRepository : ListingRepository`, использующий Ktor `HttpClient`.
- `SarqytViewModel.placeOrder()` использует хардкод `userId = "usr_demo_001"` — должен браться из
  сохранённой сессии (JWT) после подключения auth.

---

## 7. Порядок реализации (маппинг на roadmap из CHANGELOG.md)

1. **Фундамент:** Auth + онбординг + `/listings` (read-only) + `/orders` (без реальной оплаты,
   заглушка "мгновенное подтверждение") — чтобы клиент вообще смог подключиться к реальному API
   вместо мока.
2. **Kaspi Pay:** реальная интеграция оплаты заказов (4.4) — заменяет заглушку из шага 1.
3. **v1.3.0 — Эко-сертификат:** генерация PDF/PNG, GCS, эндпоинты 4.6.
4. **v1.5.0 — Профиль:** эндпоинты профиля/настроек (расширение `/me`, `PATCH /me`).

---

## 8. Открытые вопросы к продукту (уточнить перед стартом)

- Kaspi Pay: подключение через готовое SDK/API Kaspi для юрлиц или через сторонний эквайринг-агрегатор?
  Нужен договор с Kaspi Bank — уточнить, кто отвечает за оформление.
- SMS-провайдер для верификации телефона (регистрация сейчас предполагается по номеру, судя по
  `PhoneInput` логике в git-истории — "phone input accepts digits freely after +7 prefix").
  Обычно казахстанские сервисы: Mobizon, SMSC, Semaphore и т.п.
  ЛИБО регистрация только через Google/Apple social login — тогда SMS не нужен вовсе.
- Нужен ли отдельный refresh-token flow или достаточно долгоживущего JWT (например, 30 дней с
  повторным логином по истечении)?
