# ─────────────────────────────────────────────────────────────
# Этап 1: сборка Ktor-сервера
# ─────────────────────────────────────────────────────────────
FROM eclipse-temurin:24-jdk AS build

WORKDIR /src

# Сначала только файлы сборки — слой с ~/.gradle кэшируется
# и не пересобирается при правке кода.
COPY gradlew settings.gradle.kts build.gradle.kts gradle.properties ./
COPY gradle gradle
COPY core/build.gradle.kts core/
COPY server/build.gradle.kts server/

# Мобильные и веб-модули для серверной сборки не нужны, а Android SDK
# в образе нет (:baselineprofile — тоже Android-модуль). Оставляем
# только :core и :server.
RUN sed -i '/include(":shared")/d;/include(":androidApp")/d;/include(":partnerAndroidApp")/d;/include(":webApp")/d;/include(":baselineprofile")/d' settings.gradle.kts

COPY core/src core/src
COPY server/src server/src

RUN ./gradlew --no-daemon :server:installDist

# ─────────────────────────────────────────────────────────────
# Этап 2: рантайм
# ─────────────────────────────────────────────────────────────
FROM eclipse-temurin:24-jre

# Шрифт с кириллицей: из него собирается PDF договора, который партнёр
# подписывает ЭЦП. Без него PDFBox рисует пустые прямоугольники вместо
# текста — стандартные шрифты PDF кириллицы не содержат вовсе.
# Liberation Serif — метрически совместимая замена Times New Roman: весь
# юридический комплект набран Times New Roman 12 pt, а сам он в Linux-образ
# по лицензии не ставится. DejaVu — запасной.
RUN apt-get update \
    && apt-get install -y --no-install-recommends fonts-liberation fonts-dejavu-core \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app
COPY --from=build /src/server/build/install/server/ ./

# Приложение не должно ходить под root.
RUN useradd --system --uid 10001 sarqyt && chown -R sarqyt /app

# Каталог фотографий заводим здесь, хотя туда монтируется том.
#
# Docker переносит на новый именованный том владельца и права того
# каталога, который лежит в образе. Каталога не было — том создавался
# принадлежащим root, а процесс ходит под uid 10001 и записать в него
# не мог: загрузка фото из кабинета падала с 500 и «что-то пошло не так
# на сервере» на любом файле.
RUN mkdir -p /data/media /data/audit && chown -R sarqyt /data && chmod 700 /data/audit

USER sarqyt

EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=3s --start-period=20s \
    CMD ["/bin/sh", "-c", "wget -qO- http://127.0.0.1:8080/health || exit 1"]

ENTRYPOINT ["./bin/server"]
