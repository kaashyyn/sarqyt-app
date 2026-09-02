# Ссылки блогеров

Одна ссылка `https://sarqytapp.com/go/<код>` на всех. Что с ней
происходит:

```
блогер даёт https://sarqytapp.com/go/aizhan
        │
        ├─ приложение УЖЕ стоит
        │     система перехватывает ссылку (App Links / Universal Links)
        │     и открывает приложение, минуя браузер и наш сервер
        │
        └─ приложения НЕТ → браузер → наш сервер, GET /go/aizhan
              ├─ Android → 302 → Play + &referrer=aizhan
              ├─ iPhone  → 302 → App Store  (кода передать некуда)
              │            apps.apple.com/kz/app/sarqyt-app/id6803882511
              └─ прочее  → страница с QR и промокодом
```

## Почему на iOS всё иначе

Это главное, что нужно понимать при разговоре с блогером, и главное,
что объясняет разрыв в цифрах.

**Android.** Параметр `referrer` из адреса Play сохраняется при
установке и отдаётся приложению через Play Install Referrer API. Код
доезжает сам, человек ничего не делает. Это измерение.

**iOS.** Apple не передаёт приложению ничего об источнике установки —
ни в каком виде, ни через какой API. Единственный честный способ узнать
блогера — попросить человека ввести код руками. Поэтому страница-фолбэк
показывает промокод крупно, а в онбординге есть необязательное поле.

Фингерпринт по IP и User-Agent — тот приём, которым эту дыру закрывают
AppsFlyer и Branch, — сознательно не сделан. Он даёт 70–85% точности,
разваливается на общем Wi-Fi и NAT операторов, требует хранить сырые
адреса и описывать это в политике приватности. Хэш адреса в
`referral_clicks` на такой случай лежит, но матчинг не включён.

Отсюда в отчёте два разных числа: «привязок» всего и «из них измерено».
Второе — это Android. Складывать их в одно значило бы обещать точность,
которой на iOS не существует.

## Что где лежит

| Слой | Файл |
|---|---|
| Контракт, разбор ссылки и `referrer` | `core/…/api/ReferralContract.kt` |
| Таблицы `referral_codes`, `referral_clicks`, поля в `users` | `server/…/db/Schema.kt` |
| Развилка по платформе, атрибуция, отчёт | `server/…/service/ReferralService.kt` |
| `GET /go/<код>`, страница-фолбэк, `POST /referral/attach` | `server/…/routes/ReferralRoutes.kt` |
| Вкладка «Блогеры» в панели | `webApp/…/admin/AdminReferrals.kt` |
| Приложение: три источника кода | `shared/…/referral/Referrals.kt` |
| Android: Install Referrer | `shared/src/androidMain/…/referral/Referrals.android.kt` |
| Android: перехват ссылок | `androidApp/…/AndroidManifest.xml`, `MainActivity.kt` |
| iOS: Universal Links | `iosApp/iosApp/iosApp.entitlements`, `iOSApp.swift` |
| Файлы для сторов | `deploy/well-known/` |

## Как завести блогера

1. Админка → «Блогеры» → код латиницей (его будут диктовать голосом),
   имя, ставка за заказ в ₸ (можно 0 — бартер).
2. «Скопировать ссылку» → отдать. Код звучит в видео голосом: на iPhone
   это единственный работающий путь.
3. Отчёт там же: переходы, привязки, заказы, начислено.

Выключение ссылки не удаляет её: приведённые люди остаются в отчёте,
а сама ссылка начинает вести на обычную страницу «скачать приложение».

## Почему переходов всегда больше установок

Нормальные причины, о которых стоит сказать блогеру заранее:

* человек посмотрел и не поставил — это основная масса;
* поставил не сразу, а через день с другого устройства;
* на iPhone не ввёл промокод.

Что в счётчик **не** попадает: превью ссылки в Telegram и WhatsApp
(мессенджер дёргает адрес на каждую пересылку — без отсечки один репост
выглядел бы как сотня переходов), боты и краулеры, а также больше
30 переходов в минуту с одного адреса.

## Проверка живьём

```bash
# Android → Play с кодом
curl -s -o /dev/null -w '%{http_code} %{redirect_url}\n' \
  -A "Mozilla/5.0 (Linux; Android 14; Pixel 8)" https://sarqytapp.com/go/test

# iPhone → App Store
curl -s -o /dev/null -w '%{http_code} %{redirect_url}\n' \
  -A "Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X)" https://sarqytapp.com/go/test

# компьютер → страница с QR
curl -s https://sarqytapp.com/go/test | head -20

# App Links на устройстве
adb shell pm get-app-links com.sarqytapp
adb shell am start -a android.intent.action.VIEW -d "https://sarqytapp.com/go/test"

# Install Referrer вручную (эмулятор)
adb shell am broadcast -a com.android.vending.INSTALL_REFERRER \
  -n com.sarqytapp/com.android.installreferrer.api.InstallReferrerReceiver \
  --es "referrer" "aizhan"
```

Universal Links на iOS проверяются только на живом устройстве и только
после того, как `apple-app-site-association` уже лежит на домене: iOS
скачивает его в момент установки приложения, а не при первом переходе.
Переустановка приложения — обязательный шаг после правки этого файла.
