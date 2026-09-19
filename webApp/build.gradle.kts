import java.security.MessageDigest

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
}

/**
 * Настройки сборки сайта.
 *
 * `apiBaseUrl` — абсолютный адрес бэкенда. Нужен, когда сайт и API живут
 * на разных доменах (GitHub Pages + отдельный хостинг). Если пусто, сайт
 * ходит на тот же origin, рассчитывая на прокси /api в nginx.
 *
 * `basePath` — префикс пути. У project page на GitHub Pages это `/sarqyt/`,
 * а не корень, иначе бандл и иконки не найдутся.
 */
val webApiBaseUrl: String = providers.gradleProperty("apiBaseUrl").getOrElse("")
val webBasePath: String = providers.gradleProperty("basePath").getOrElse("/")

val generateWebConfig by tasks.registering {
    val outputDir = layout.buildDirectory.dir("generated/webConfig")
    inputs.property("apiBaseUrl", webApiBaseUrl)
    inputs.property("basePath", webBasePath)
    outputs.dir(outputDir)

    doLast {
        val dir = outputDir.get().asFile.resolve("com/sarqyt/web")
        dir.mkdirs()
        dir.resolve("WebConfig.kt").writeText(
            """
            package com.sarqyt.web

            /** Сгенерировано сборкой из -PapiBaseUrl и -PbasePath. Не редактировать. */
            object WebConfig {
                const val API_BASE_URL = "$webApiBaseUrl"
                const val BASE_PATH = "$webBasePath"
            }

            """.trimIndent(),
        )
    }
}

kotlin {
    js(IR) {
        outputModuleName.set("sarqyt-web")
        browser {
            commonWebpackConfig {
                outputFileName = "sarqyt-web.js"
            }
            testTask { enabled = false }
        }
        binaries.executable()
    }

    sourceSets {
        val jsMain by getting {
            kotlin.srcDir(generateWebConfig)
            dependencies {
                implementation(compose.runtime)
                // Compose HTML — DOM-рендеринг вместо canvas: настоящая вёрстка,
                // индексируемая поисковиками, и бандл в разы меньше wasm-canvas.
                implementation(compose.html.core)
                implementation(libs.kotlinx.coroutines.core)

                // Те же модели и контракт API, что у сервера и приложения.
                implementation(project(":core"))
                implementation(libs.ktor.client.js)
                implementation(libs.ktor.client.content.negotiation)
                implementation(libs.ktor.serialization.kotlinx.json)
                implementation(libs.kotlinx.serialization.json)
            }
        }
    }
}

/**
 * Подставляет базовый путь в HTML. На GitHub Pages сайт лежит не в корне,
 * а относительный `<script src="sarqyt-web.js">` со страницы /sarqyt/partner
 * искал бы бандл в /sarqyt/partner/ — тег <base> это чинит.
 */
tasks.named<ProcessResources>("jsProcessResources") {
    inputs.property("basePath", webBasePath)
    filesMatching("*.html") {
        filter { line -> line.replace("__BASE_PATH__", webBasePath) }
    }
}

/**
 * GitHub Pages не умеет SPA-роутинг: на /partner он отдаёт 404.html.
 * Кладём туда копию index.html, и маршрут начинает работать.
 */
val copyPagesFallback by tasks.registering(Copy::class) {
    from(layout.buildDirectory.file("dist/js/productionExecutable/index.html"))
    into(layout.buildDirectory.dir("dist/js/productionExecutable"))
    rename { "404.html" }
}

tasks.named("jsBrowserDistribution") {
    // При изменении бандла браузер должен загрузить новую версию сразу.
    doLast {
        val output = layout.buildDirectory.dir("dist/js/productionExecutable").get().asFile
        val bundle = output.resolve("sarqyt-web.js")
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(bundle.readBytes()).take(8).joinToString("") { "%02x".format(it) }
        val index = output.resolve("index.html")
        index.writeText(index.readText().replace(
            Regex("sarqyt-web\\.js(?:\\?v=[a-f0-9]+)?"),
            "sarqyt-web.js?v=$hash",
        ))
    }
    finalizedBy(copyPagesFallback)
}
