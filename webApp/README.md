# Sarqyt App Web — витрина на Compose HTML

Три страницы в одном бандле: витрина `/`, кабинет заведения `/partner`
и админ-панель `/admin`. Роутинг — по `window.location.pathname` в `Main.kt`;
nginx отдаёт `index.html` на любой путь, отдельной настройки не нужно.

Сайт-витрина в стиле `wolt.com/ru/discovery`, но в зелёной палитре Sarqyt App.
Написан на Kotlin/JS + **Compose HTML** (`compose.html.core`), без единого
рукописного CSS/HTML-файла: разметка — composable-функции, стили —
типизированный `StyleSheet` в [Styles.kt](src/jsMain/kotlin/com/sarqyt/web/Styles.kt).

## Почему Compose HTML, а не Compose для Wasm

Wasm-canvas рисует UI в `<canvas>`: получается ~3 МБ бандла, нет текста в
DOM и, соответственно, ни SEO, ни выделения текста, ни нативного скролла.
Compose HTML отдаёт настоящий DOM — для маркетинговой витрины это то, что нужно.
Текущий бандл: **560 КБ (154 КБ gzip)**.

## Запуск

```bash
# дев-сервер с hot reload на http://localhost:8080
./gradlew :webApp:jsBrowserDevelopmentRun --continuous

# продакшн-сборка → webApp/build/dist/js/productionExecutable/
./gradlew :webApp:jsBrowserDistribution
```

Содержимое `productionExecutable/` — статика, кладётся на любой хостинг
(GitHub Pages, Netlify, бакет).

## Docker

```bash
docker compose up -d --build     # http://localhost:8080
docker compose logs -f web
docker compose down
```

Образ двухэтапный: `eclipse-temurin:17-jdk` собирает бандл, `nginx:1.27-alpine`
его раздаёт с gzip. Итоговый образ — **78 МБ**, JDK и Gradle в него не попадают.
`:shared` и `:androidApp` вырезаются из `settings.gradle.kts` внутри сборки:
для веба они не нужны, а Android SDK в образе нет.

## Структура

| Файл | Что внутри |
|---|---|
| `Main.kt` | `AppState` (город, категория, поиск, корзина, избранное, тема) и сборка страницы |
| `Styles.kt` | дизайн-токены + все стили; тема переключается атрибутом `data-theme` на `<html>` |
| `Data.kt` | города, категории, заведения, баннеры, форматирование ₸ и склонения |
| `Header.kt` | шапка: логотип, выбор города, поиск, тема, язык, корзина |
| `Sections.kt` | карусели категорий и баннеров, подборки, сетка «Все предложения», счётчики |
| `VenueCard.kt` | карточка заведения |
| `Footer.kt` | подвал |
| `Icons.kt` | инлайновые SVG, включая знак логотипа |

## Данные

Контент пока статический (`Data.kt`). Когда появится публичный API из
[BACKEND_TZ.md](../BACKEND_TZ.md), `AppState` меняется на загрузку через Ktor —
остальной код трогать не придётся.

## Палитра

Совпадает с приложением (`shared/.../ui/theme/Theme.kt`): `#10B981` —
основной зелёный, тёмная тема по умолчанию, светлая переключается кнопкой.
