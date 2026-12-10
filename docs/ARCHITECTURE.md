# Архитектура Sarqyt

## 1. Общая схема

```mermaid
flowchart TB
    subgraph Mobile["Мобильные клиенты (Kotlin Multiplatform)"]
        direction LR
        CA["Покупатель<br/>Android · iOS"]
        PA["Партнёр<br/>Android · iOS"]
    end
    subgraph Web["Браузер (Kotlin/JS)"]
        direction LR
        WS["Витрина"]
        WP["Кабинет партнёра"]
        WA["Админка"]
    end
    subgraph Edge["Периметр"]
        CF["Cloudflare<br/>DNS · WAF · CDN"]
        NG["nginx<br/>TLS · rate limits · заголовки"]
    end
    subgraph Backend["Сервер (Docker Compose)"]
        API["Ktor API<br/>JVM 17"]
        PG[("PostgreSQL 16")]
        MED[["Хранилище медиа"]]
    end
    subgraph External["Внешние сервисы"]
        PAY["Kaspi · iPay"]
        SIG["NCALayer · SIGEX · mGov<br/>(ЭЦП)"]
        POS["iiko · Poster · r_keeper"]
        FCM["Firebase Cloud Messaging"]
        MAIL["Resend (почта)"]
        TG["Telegram"]
        IDP["Google · Apple Sign-In"]
    end

    Mobile --> CF
    Web --> CF
    CF --> NG --> API
    API --> PG
    API --> MED
    API <--> PAY
    API <--> SIG
    API --> POS
    API --> FCM
    API --> MAIL
    API <--> TG
    API --> IDP
```

## 2. Слои кода

```mermaid
flowchart LR
    subgraph core[":core — commonMain"]
        M["model/<br/>Listing, Order, Venue, User…"]
        K["api/<br/>ApiContract, PartnerContract,<br/>AdminContract, PosContract…"]
    end
    subgraph shared[":shared"]
        UI["ui/ — экраны Compose"]
        VM["viewmodel/ — состояние"]
        NET["network/ — Ktor-клиент"]
        PL["platform/ — expect/actual"]
    end
    subgraph server[":server"]
        R["routes/"]
        SV["service/"]
        DB["db/ — Exposed-схема"]
        SEC["security/ · monitor/ · pos/"]
    end
    subgraph web[":webApp"]
        WUI["страницы Compose HTML"]
        WNET["net/WebApi"]
    end

    UI --> VM --> NET --> K
    PL -.-> VM
    WUI --> WNET --> K
    R --> SV --> DB
    R --> K
    SV --> M
```

**Почему так.** Контракт API (`:core/api`) — единственное место, где
описаны пути, запросы и ответы. Сервер реализует его, клиенты его вызывают,
и всё это проверяет компилятор. В `:core` нет зависимостей от UI и
сетевых библиотек, поэтому он собирается для всех четырёх платформ.

### Платформенный код (`expect/actual`)

| Возможность | Android | iOS |
|---|---|---|
| Хранение токенов | Android Keystore (AES-GCM) | Keychain |
| Биометрия | BiometricPrompt | LocalAuthentication |
| Карта | Google Maps Compose | MapKit |
| Сканер QR | ZXing | AVFoundation |
| Вход через Google/Apple | Credential Manager | AuthenticationServices |
| Целостность устройства | проверки root | проверки jailbreak |

## 3. Ключевой сценарий: покупка бокса

```mermaid
sequenceDiagram
    autonumber
    actor U as Покупатель
    participant App as Приложение
    participant API as Ktor API
    participant DB as PostgreSQL
    participant Pay as Платёжный шлюз
    actor P as Заведение

    U->>App: «Забронировать»
    App->>API: POST /payments (Idempotency-Key)
    API->>DB: SELECT … FOR UPDATE (merchant → listing)
    API->>DB: резерв бокса, платёж PENDING с TTL
    API->>Pay: создать счёт / QR
    API-->>App: PaymentIntent
    U->>Pay: оплата
    Pay-->>API: webhook
    API->>DB: PENDING → PAID, создать заказ, QR-код выдачи
    API-->>App: push «Заказ оплачен»
    U->>P: показывает QR в окно выдачи
    P->>API: сканирование QR в Partner-приложении
    API->>DB: заказ → PICKED_UP
```

Решения, которые здесь важны:

- **Идемпотентность.** Повтор запроса с тем же ключом возвращает тот же
  платёж, а не резервирует второй бокс. Это защищает от двойного
  списания при плохой мобильной сети.
- **Постоянный порядок блокировок.** Заведение блокируется раньше
  предложения, и при публикации, и при резерве. Дедлоков нет, а
  отключение заведения не может пересечься с покупкой.
- **Резерв с TTL и сверка перед отменой.** Фоновая задача освобождает
  неоплаченные боксы, но сначала спрашивает шлюз, не прошла ли оплата.
  Так вебхук, потерянный во время передеплоя, не превращается в
  «деньги списаны, заказа нет».
- **Аудит платежей.** Каждое событие (создание, повтор, подтверждение,
  отмена) пишется в журнал `PaymentAudit`.

## 4. Подписание договоров ЭЦП

Заведения подписывают договор присоединения ключом НУЦ РК. Сервер сам
разбирает CMS/PKCS#7 (`security/CmsSignature.kt`, `CmsEncoding.kt`):
проверяет подпись, цепочку до закреплённого набора корневых сертификатов
НУЦ (PKIX `CertPathValidator`), срок действия и совпадение БИН/ИИН в сертификате с реквизитами
заведения. Принимаются NCALayer (браузер), SIGEX и eGov mobile (mGov).

## 5. Безопасность

- JWT с привязкой к устройству и отзывом сессий, одноразовые коды входа
  (хранятся как HMAC-SHA256, живут 5 минут), TOTP для админов.
- Вход через Google и Apple: ID-токен проверяется по JWKS провайдера
  (подпись, `aud`, `iss`, срок).
- Rate limiting на уровне nginx и приложения, блок-лист IP, журнал
  событий безопасности, алерты в Telegram.
- Секреты только в окружении; CI проверяет историю gitleaks, код на
  хардкоды (`tools/check-hardcode.sh`), зависимости Grype.
- На клиентах токены лежат только в Keychain/Keystore. Хранение и выход
  из аккаунта покрыты регрессионными тестами, в том числе на реальном
  Keychain в симуляторе iOS.

## 6. Инфраструктура и поставка

```mermaid
flowchart LR
    Dev["Разработчик"] -->|Merge Request| GL["GitLab CI<br/>gitleaks · хардкоды · тесты · сборка"]
    Dev -->|push| GH["GitHub Actions<br/>Android CI · Security · Dependabot"]
    GL -->|готовые образы| Prod["VM: Docker Compose<br/>api · web · postgres"]
    Prod -->|шифрованные бэкапы GPG| Bk[("Бэкапы")]
```

- Сервер и сайт собираются в Docker-образы; база не опубликована наружу,
  API и веб слушают только loopback за nginx.
- Фоновые задачи (истечение неоплаченных броней, просроченные заказы,
  опрос Telegram-бота) работают корутинами внутри API и systemd-таймером.
- Android: Baseline Profile; замеры кадров и прокрутки лежат в
  [`docs/performance`](performance).
