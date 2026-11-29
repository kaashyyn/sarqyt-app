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
| Сканирование QR | `zxing-android-embedded` | AVFoundation (`AVCaptureMetadataOutput`) |
| Хранилище | DataStore, `filesDir` | DataStore, `Documents` |
| Открытие ссылки оплаты | `Intent.ACTION_VIEW` | `UIApplication.openURL` |

**Сканеру на iOS не нужна библиотека** — распознавание QR встроено в систему,
экран камеры собран руками в `QrScanner.ios.kt`. На Android для этого подключён
готовый экран `zxing-android-embedded`, и его нужно один раз зарегистрировать
в активити (`initSarqytQrScanner` в `MainActivity`): позже создания активити
`registerForActivityResult` вызывать нельзя. Камере нужен
`NSCameraUsageDescription` в `Info.plist` — разрешение спрашивается по нажатию
кнопки в билете заказа.

**Карте на iOS не нужен ключ API** — MapKit встроен в систему. Это заметное отличие
от Android, где без `MAPS_API_KEY` карта остаётся пустой.

## Конфигурация

Адрес бэкенда подставляет сборка: настройка `SARQYT_API_BASE_URL` в таргете
`iosApp` — `http://localhost:8080` в Debug и `https://api.sarqytapp.com`
в Release, а `Info.plist` берёт её как `$(SARQYT_API_BASE_URL)`. Префикс
в имени обязателен: настройки Xcode передаются скриптовой фазе как
переменные окружения, и настройка с именем `API_BASE_URL` перебивала бы
одноимённый секрет в сборке Android, которую эта фаза запускает. Раньше адрес
был вписан в `Info.plist` руками, и в TestFlight уезжала сборка, которая
ходит на localhost, то есть не видит сервера вовсе.

Ссылка оплаты Kaspi — ключ `KaspiPayUrl` там же (аналог `KASPI_PAY_URL`
из `BuildConfig` на Android). Пусто — платёж инициирует сервер, и это
нормальный боевой режим.

## Иконка

`iosApp/iosApp/Assets.xcassets/AppIcon.appiconset` — один файл 1024×1024
без альфа-канала (App Store прозрачность в иконке не принимает), собран
из того же `store/play/icon.svg`, что и иконка Play. Каталог подключён
к таргету, `ASSETCATALOG_COMPILER_APPICON_NAME = AppIcon` уже стоял.

## Сборка и загрузка в App Store Connect

Автоподпись для архива не годится: Xcode идёт за профилем *iOS App Development*
и падает на «team has no devices». Профиль App Store (`Sarqyt App Store`) и
сертификат `Apple Distribution` уже есть локально, поэтому подпись задаём руками
прямо в команде. `-archivePath` — вне репозитория: он лежит в iCloud, и `codesign`
спотыкается на `com.apple.FinderInfo`.

```bash
# 1. Поднять номер сборки: CURRENT_PROJECT_VERSION в iosApp.xcodeproj.
#    App Store Connect не принимает второй раз ту же пару версия+сборка.

# 2. Архив
# Подпись автоматическая. Ручной профиль «Sarqyt App Store» больше не
# годится: в нём нет пушей (aps-environment), а пакеты Firebase из SPM
# не принимают заданный вручную профиль.
xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -configuration Release \
  -destination 'generic/platform=iOS' -archivePath ~/Desktop/Sarqyt.xcarchive \
  -allowProvisioningUpdates archive

# 3. Экспорт с загрузкой (destination=upload в ExportOptions.plist)
xcodebuild -exportArchive -archivePath ~/Desktop/Sarqyt.xcarchive \
  -exportOptionsPlist store/appstore/ExportOptions.plist \
  -exportPath ~/Desktop/sarqyt-export -allowProvisioningUpdates
```

Авторизацию берёт аккаунт, подключённый в Xcode. Рядом лежит
`ExportOptions-local.plist` — тот же профиль, но `destination=export`:
собрать `.ipa` на диск, ничего не отправляя.

## Чего ещё нет

- **Нет CI для iOS.** Сборка и загрузка в TestFlight делаются с ноутбука;
  на GitHub Actions нет ни сертификата, ни профиля.
- **Платный аккаунт Apple Developer** нужен для TestFlight: бесплатный
  Apple ID даёт сборку на 7 дней и только по кабелю.
