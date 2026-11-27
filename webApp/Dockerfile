# ─────────────────────────────────────────────────────────────
# Этап 1: сборка Kotlin/JS бандла
# ─────────────────────────────────────────────────────────────
FROM eclipse-temurin:17-jdk AS build

WORKDIR /src

# Сначала только то, что нужно Gradle для резолва зависимостей —
# слой с ~/.gradle кэшируется и не пересобирается при правке кода.
COPY gradlew settings.gradle.kts build.gradle.kts gradle.properties ./
COPY gradle gradle
COPY core/build.gradle.kts core/
COPY webApp/build.gradle.kts webApp/

# settings.gradle.kts подключает :shared, :androidApp и :server — для
# веб-сборки они не нужны, а Android SDK в образе нет. Оставляем :core
# (от него зависят модели) и :webApp. :baselineprofile — тоже Android-модуль,
# он существует только ради профиля запуска приложения.
RUN sed -i '/include(":shared")/d;/include(":androidApp")/d;/include(":partnerAndroidApp")/d;/include(":server")/d;/include(":baselineprofile")/d' settings.gradle.kts && \
    ./gradlew --no-daemon :webApp:dependencies --configuration jsCompileClasspath > /dev/null || true

COPY core/src core/src
COPY webApp/src webApp/src
RUN ./gradlew --no-daemon :webApp:jsBrowserDistribution

# ─────────────────────────────────────────────────────────────
# Этап 2: раздача статики
# ─────────────────────────────────────────────────────────────
# Стабильная ветка: 1.27 больше не получает исправлений безопасности.
FROM nginx:1.30.7-alpine

COPY --from=build /src/webApp/build/dist/js/productionExecutable/ /usr/share/nginx/html/
COPY webApp/nginx.conf /etc/nginx/conf.d/default.conf

EXPOSE 80

# Именно 127.0.0.1, а не localhost: в контейнере localhost резолвится
# в ::1, nginx слушает только IPv4 — и healthcheck вечно красный.
HEALTHCHECK --interval=30s --timeout=3s --start-period=5s \
    CMD wget -qO- http://127.0.0.1/ > /dev/null || exit 1
