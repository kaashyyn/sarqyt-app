# iOS-версия Sarqyt App

Приложение собрано на Compose Multiplatform: **весь UI, ViewModel и хранилище живут
в модуле `:shared`** и одинаковы на обеих платформах. `androidApp` и `iosApp` — тонкие
хосты, которые дают общему коду окно.

## Запуск на симуляторе

```bash
# 1. Поднять симулятор
xcrun simctl boot "iPhone 17"
open -a Simulator

# 2. Собрать (gradle-сборка Kotlin-фреймворка запускается из Xcode автоматически)
xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp \
  -configuration Debug -destination 'platform=iOS Simulator,name=iPhone 17' build

# 3. Поставить и запустить
APP=$(xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp \
  -configuration Debug -destination 'platform=iOS Simulator,name=iPhone 17' \
  -showBuildSettings 2>/dev/null | awk -F' = ' '/ TARGET_BUILD_DIR/{d=$2} / FULL_PRODUCT_NAME/{n=$2} END{print d"/"n}')
xcrun simctl install "iPhone 17" "$APP"
xcrun simctl launch "iPhone 17" com.sarqytapp
```

Или просто открыть `iosApp/iosApp.xcodeproj` в Xcode и нажать Run.

> **Не задавайте `-derivedDataPath` внутри репозитория.** Проект лежит на Рабочем столе,
> который синхронизируется с iCloud; синхронизация вешает на бандл атрибут
> `com.apple.FinderInfo`, и `codesign` падает с ошибкой
> «resource fork, Finder information, or similar detritus not allowed».
> Стандартный DerivedData вне iCloud такой проблемы не создаёт.

## Запуск на реальном iPhone

1. Открыть `iosApp/iosApp.xcodeproj` в Xcode.
2. Target `iosApp` → Signing & Capabilities → выбрать свою команду (Team).
   Бесплатный Apple ID подойдёт, но сборка проживёт 7 дней и ставится только кабелем.
3. Выбрать подключённый iPhone и нажать Run.

`PRODUCT_BUNDLE_IDENTIFIER` = `com.sarqytapp`. Для бесплатного аккаунта его,
возможно, придётся сделать уникальным (например, `com.<ваш-ник>.sarqyt`).

## Что отличается от Android

Общего кода — почти всё. Платформенных реализаций четыре, они лежат в
`shared/src/{androidMain,iosMain}/kotlin/com/sarqyt/platform/`:

| Возможность | Android | iOS |
|---|---|---|
| Карта | Google Maps Compose | MapKit (`MKMapView` через `UIKitView`) |
| QR заказа | zxing | CoreImage (`CIQRCodeGenerator`) |
| Хранилище | DataStore, `filesDir` | DataStore, `Documents` |
| Открытие ссылки оплаты | `Intent.ACTION_VIEW` | `UIApplication.openURL` |

**Карте на iOS не нужен ключ API** — MapKit встроен в систему. Это заметное отличие
от Android, где без `MAPS_API_KEY` карта остаётся пустой.

## Конфигурация

Ссылка оплаты Kaspi задаётся в `iosApp/iosApp/Info.plist`, ключ `KaspiPayUrl`
(аналог `KASPI_PAY_URL` из `BuildConfig` на Android). Пустое значение —
приложение работает в демо-режиме и честно сообщает, что деньги не списываются.

## Чего ещё нет

- **Иконки приложения.** В проекте нет `Assets.xcassets`, на домашнем экране
  показывается заглушка. Для TestFlight иконка обязательна.
- **Только портретная ориентация** и только iPhone (`TARGETED_DEVICE_FAMILY = 1`).
- **Онбординг, оплата и каталог по-прежнему на моках** — как и на Android,
  бэкенда пока нет.
