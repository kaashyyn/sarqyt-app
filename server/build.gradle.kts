plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.kotlinSerialization)
    application
}

kotlin {
    jvmToolchain(17)
}

application {
    mainClass.set("com.sarqyt.server.ApplicationKt")
}

dependencies {
    // Netty обслуживает весь входящий HTTP, jackson разбирает JWT-ключи —
    // обе библиотеки приезжают транзитивно и обе приезжали с известными
    // CVE (см. docs/SECURITY_AUDIT.md §7). BOM поднимает их до версий
    // без уязвимостей, не дожидаясь, пока это сделает Ktor.
    implementation(platform(libs.netty.bom))
    implementation(platform(libs.jackson.bom))

    constraints {
        implementation("com.google.guava:guava:33.8.0-jre") {
            because("Fix CVE-2026-102554 and CVE-2026-118042 in the transitive jwks-rsa dependency")
        }
    }

    // Модели и контракт API — те же классы, что у клиентов.
    implementation(project(":core"))

    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.netty)
    implementation(libs.ktor.server.content.negotiation)
    implementation(libs.ktor.server.status.pages)
    implementation(libs.ktor.server.cors)
    implementation(libs.ktor.server.call.logging)
    implementation(libs.ktor.server.default.headers)
    implementation(libs.ktor.server.auth)
    implementation(libs.ktor.server.auth.jwt)
    implementation(libs.ktor.serialization.kotlinx.json)

    implementation(libs.exposed.core)
    implementation(libs.exposed.jdbc)
    implementation(libs.exposed.java.time)
    implementation(libs.hikari)
    // PostgreSQL — прод и docker-compose; H2 в режиме совместимости —
    // локальный запуск и тесты без поднятого докера.
    implementation(libs.postgresql)
    implementation(libs.h2)

    implementation(libs.logback.classic)

    // Кодировщик QR: сервер рисует код выдачи заведения в SVG (см. QrSvg.kt).
    implementation(libs.zxing.core)

    // Договор партнёра: PDF собирается на сервере (ContractDocument.kt),
    // а подпись ЭЦП НУЦ РК разбирается и проверяется как CMS (CmsSignature.kt).
    // Проверять подпись на клиенте нельзя: клиент — это как раз тот, кто
    // может соврать, что подписал.
    implementation(libs.pdfbox)
    implementation(libs.bouncycastle.prov)
    implementation(libs.bouncycastle.pkix)

    testImplementation(kotlin("test"))
    testImplementation(libs.ktor.server.test.host)
}

tasks.test {
    useJUnitPlatform()
}

// Образец договора присоединения для сайта: блоки текста из ContractDocument
// в JSON, из которого tools/generate_legal_package.py собирает .docx.
tasks.register<JavaExec>("exportContractSample") {
    group = "documentation"
    description = "Выгрузить текст договора присоединения для образца .docx"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.sarqyt.server.tools.ContractSampleExportKt")
    val out = providers.gradleProperty("out").orElse(layout.buildDirectory.file("contract-sample.json").map { it.asFile.path })
    val date = providers.gradleProperty("date").orElse("")
    argumentProviders.add(CommandLineArgumentProvider { listOf(out.get(), date.get()) })
}
