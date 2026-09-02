import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidTest)
    alias(libs.plugins.kotlinAndroid)
    alias(libs.plugins.baselineProfile)
}

/**
 * Модуль существует ради одной команды:
 *
 *     ./gradlew :androidApp:generateBaselineProfile
 *
 * Она поднимает приложение на подключённом устройстве или эмуляторе,
 * записывает, какие классы и методы выполняются при холодном старте и
 * прокрутке витрины, и кладёт результат в
 * `androidApp/src/release/generated/baselineProfile/baseline-prof.txt`.
 * Этот файл едет в релиз, и ART компилирует перечисленное заранее —
 * первый запуск после установки перестаёт быть самым медленным.
 *
 * Профиль стоит перегенерировать, когда заметно меняются стартовые экраны.
 */
android {
    namespace = "com.sarqyt.baselineprofile"
    compileSdk = 36

    defaultConfig {
        // Профиль записывается через ART-профайлер: он есть с API 28.
        minSdk = 28
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    targetProjectPath = ":androidApp"
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

// Имя пакета собираемого приложения — тесту: он не знает, какой вариант
// приложения плагин собрал под запись профиля (у debug, например, свой
// суффикс `.debug`), а запускать надо именно его.
androidComponents {
    onVariants { variant ->
        val artifactsLoader = variant.artifacts.getBuiltArtifactsLoader()
        variant.instrumentationRunnerArguments.put(
            "targetAppId",
            variant.testedApks.map { artifactsLoader.load(it)?.applicationId ?: "" },
        )
    }
}

baselineProfile {
    // Эмулятор или телефон по кабелю: управляемых устройств в проекте нет.
    useConnectedDevices = true
}

dependencies {
    implementation(libs.junit)
    implementation(libs.androidx.test.ext.junit)
    implementation(libs.androidx.test.uiautomator)
    implementation(libs.androidx.benchmark.macro.junit4)
}
