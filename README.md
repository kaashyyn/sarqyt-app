# Sarqyt

**Сервис спасения еды в Казахстане.** Кафе, пекарни и кофейни в конце дня
выставляют непроданное в «боксах» со скидкой, покупатель бронирует и
оплачивает бокс в приложении и забирает его по QR-коду в окно выдачи.

[![Android CI](https://github.com/triixoo/sarqyt-app/actions/workflows/android-ci.yml/badge.svg)](https://github.com/triixoo/sarqyt-app/actions/workflows/android-ci.yml)
[![Security checks](https://github.com/triixoo/sarqyt-app/actions/workflows/security.yml/badge.svg)](https://github.com/triixoo/sarqyt-app/actions/workflows/security.yml)

| | |
|---|---|
| Сайт | [sarqytapp.com](https://sarqytapp.com) |
| iOS | [Sarqyt в App Store](https://apps.apple.com/kz/app/sarqyt-app/id6803882511) · [Sarqyt Partner](https://apps.apple.com/kz/app/sarqyt-partner/id6808230695) |
| Android | [Sarqyt в Google Play](https://play.google.com/store/apps/details?id=com.sarqytapp) · [Sarqyt Partner](https://play.google.com/store/apps/details?id=com.sarqytapp.partner) |

Проект в продакшене: настоящие заведения Алматы, реальные платежи, два
мобильных приложения в обоих магазинах, веб-витрина, кабинет партнёра и
админка.

---

## Главное техническое решение: один язык и один контракт на всю систему

Все клиенты и сервер написаны на **Kotlin Multiplatform**. Модели данных и
пути API лежат в модуле `:core` и компилируются одновременно для JVM
(сервер), Android, iOS (Kotlin/Native) и браузера (Kotlin/JS).

```mermaid
flowchart LR
    subgraph Clients["Клиенты"]
        A["Android<br/>Compose"]
        I["iOS<br/>Compose Multiplatform"]
        W["Веб и кабинет партнёра<br/>Kotlin/JS + Compose HTML"]
        P["Partner-приложения<br/>Android и iOS"]
    end
    C[":core<br/>DTO + контракт API<br/>(commonMain)"]
    S["Ktor-сервер<br/>JVM"]
    DB[("PostgreSQL 16")]
    CF["Cloudflare<br/>WAF, CDN"]
    N["nginx<br/>rate limits"]

    A & I & P -.->|"общий код :shared"| C
    W -.-> C
    S -.-> C
    A & I & W & P -->|HTTPS| CF --> N --> S --> DB
```

Если на сервере переименовать поле ответа, перестанут компилироваться
Android, iOS и веб. Целый класс ошибок рассинхрона клиента и сервера
отлавливается на этапе сборки, а не жалобой пользователя.

Подробно: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Модули

| Модуль | Платформы | Что внутри |
|---|---|---|
| [`core`](core) | JVM, Android, iOS, JS | Модели, контракты API (покупатель, партнёр, админ, POS, рефералы), чистая бизнес-логика |
| [`shared`](shared) | Android, iOS | UI на Compose Multiplatform, ViewModel, сетевой клиент, платформенные `expect/actual`: Keychain/Keystore, биометрия, геолокация, карты, сканер QR, вход через Google/Apple, проверка целостности устройства |
| [`androidApp`](androidApp), [`iosApp`](iosApp) | Android, iOS | Приложение покупателя: тонкие оболочки над `shared` |
| [`partnerAndroidApp`](partnerAndroidApp), [`partnerIosApp`](partnerIosApp) | Android, iOS | Приложение заведения: боксы, выдача заказов по QR, выплаты |
| [`webApp`](webApp) | Браузер | Витрина, кабинет партнёра и админка на Kotlin/JS |
| [`server`](server) | JVM | Ktor + Exposed + PostgreSQL: API, платежи, интеграции, мониторинг |
| [`baselineprofile`](baselineprofile) | Android | Baseline Profile для AOT-компиляции, ускоряет холодный старт |

## Что внутри сервера

- **Платежи:** интеграция с Kaspi и iPay, сверка платежей
  (`KaspiShopReconciler`), журнал аудита, реестр выплат партнёрам.
- **Электронная подпись договоров с заведениями:** проверка CMS/PKCS#7
  подписи ЭЦП НУЦ РК (NCALayer, SIGEX, mGov) с проверкой цепочки до
  корневых сертификатов и сверкой БИН/ИИН.
- **POS-интеграции:** импорт меню из iiko, Poster и r_keeper.
- **Авторизация:** JWT, одноразовые коды на почту, вход через Google и
  Apple с проверкой ID-токенов по JWKS, TOTP для администраторов.
- **Защита:** rate limiting, блок-лист IP, журнал событий безопасности,
  проверка загружаемых изображений, Cloudflare перед nginx.
- **Уведомления:** push через Firebase Cloud Messaging (Android и iOS), кампании рассылок, письма через Resend,
  бот и алерты в Telegram.
- **Рост:** реферальная программа с атрибуцией установок (Play Install
  Referrer), метрики вовлечённости и «спасённой еды» для админки.

## Качество

- **~700 автотестов**: сервер (Ktor test host, H2 в режиме
  совместимости с PostgreSQL), общая модель, UI-логика `shared`, iOS-тесты Keychain.
- **CI** (GitHub Actions и GitLab CI): сборка Android, тесты сервера,
  поиск секретов gitleaks по всей истории, своя проверка хардкодов
  ([`tools/check-hardcode.sh`](tools/check-hardcode.sh)), сканирование
  зависимостей Grype, Dependabot.
- **Никаких секретов в коде:** ключи, Client ID и адреса только в `.env`,
  `local.properties`, настройках Xcode и переменных CI. Пример конфигурации
  в [`deploy/env.example`](deploy/env.example).
- **Производительность:** замеры кадров и прокрутки на реальных устройствах
  ([`docs/performance`](docs/performance)), Baseline Profile на Android.
- История изменений по релизам: [CHANGELOG.md](CHANGELOG.md).

## Стек

Kotlin 2.2 · Compose Multiplatform 1.10 · Ktor 2.3 · Exposed · PostgreSQL 16 ·
HikariCP · kotlinx.serialization · Coroutines · Docker Compose · nginx ·
Cloudflare · GitHub Actions / GitLab CI

## Как запустить

Нужны JDK 17, Android Studio и Xcode 16+ (для iOS), Docker.

```bash
# Сервер и база локально
cp deploy/env.example .env        # заполнить значения
docker compose up -d db
./gradlew :server:run

# Тесты сервера и общей модели
./gradlew :server:test :core:jvmTest

# Android (debug)
./gradlew :androidApp:assembleDebug

# Веб
./gradlew :webApp:jsBrowserDevelopmentRun

# iOS: открыть iosApp/iosApp.xcodeproj в Xcode и запустить схему iosApp
```

Для Android нужен свой `local.properties` с ключом карт, для push свой
`firebase.xml`. В репозитории их нет намеренно.

## Известный технический долг

Мы его не прячем:

- Несколько крупных файлов (`PartnerRoot.kt`, `SarqytViewModel.kt`,
  `AdminService.kt`) нужно разбить по фичам.
- Схема БД обновляется через `SchemaUtils.createMissingTablesAndColumns`;
  переход на версионированные миграции (Flyway) запланирован.
- Ktor 2.3: транзитивные Netty и Jackson закреплены на версиях без
  известных CVE, переход на Ktor 3 запланирован.

## Лицензия

© 2026 ИП «Қараұл Шынғыс Нұрланұлы». Все права защищены. Код открыт для
ознакомления; использование, копирование и распространение без письменного
разрешения правообладателя запрещены.
