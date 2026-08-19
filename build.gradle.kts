plugins {
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidLibrary) apply false
    alias(libs.plugins.androidTest) apply false
    alias(libs.plugins.baselineProfile) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.kotlinAndroid) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.kotlinSerialization) apply false
    alias(libs.plugins.kotlinJvm) apply false
    alias(libs.plugins.dependencyCheck)
}

/**
 * Проверка зависимостей на известные уязвимости.
 *
 * Раньше не проверялось ничего: ни сканера, ни lock-файлов. Транзитивные
 * зависимости сервера (Netty под ktor-server-netty, драйверы БД) приезжают
 * в прод, и узнавать про их CVE из новостей — поздно.
 *
 * Запуск: ./gradlew dependencyCheckAggregate
 *
 * Именно Aggregate, а не Analyze: Analyze проверяет только тот проект,
 * в котором объявлен, а в корне зависимостей нет вовсе. Первый прогон
 * с ним отрапортовал «0 уязвимостей», просканировав ноль файлов, —
 * то есть выдал зелёный отчёт, ничего не проверив. Это опаснее, чем
 * отсутствие сканера: на такой отчёт полагаются.
 *
 * Первый запуск качает базу NVD (полчаса без ключа). Ключ NVD ускоряет
 * на порядок и берётся бесплатно на nvd.nist.gov/developers/request-an-api-key:
 *   ./gradlew dependencyCheckAggregate -Dnvd.api.key=<ключ>
 */
dependencyCheck {
    // High и Critical роняют сборку. Всё, что ниже, попадает в отчёт,
    // но не блокирует работу: иначе отчёт начнут игнорировать целиком.
    failBuildOnCVSS = 7.0f
    formats = listOf("HTML", "JSON")
    analyzers {
        // Ни .NET-сборок, ни npm-зависимостей в проекте нет —
        // эти анализаторы только замедляют прогон.
        assemblyEnabled = false
        nodeAudit.enabled = false
        nodeEnabled = false
        // OSS Index требует учётку Sonatype и без неё роняет весь прогон
        // («Analysis failed» на первом же jar). Данных NVD достаточно.
        ossIndex.enabled = false
    }
}
