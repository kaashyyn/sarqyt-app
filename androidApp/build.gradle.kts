import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.kotlinAndroid)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.baselineProfile)
}

// Секреты берём из local.properties (локально) или из env (CI). В репозиторий не коммитятся.
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun secret(key: String): String? = System.getenv(key) ?: localProps.getProperty(key)

/** Адрес бэкенда для debug-сборок: с эмулятора хост-машина видна так. */
val DEV_API_BASE_URL = providers.gradleProperty("sarqyt.androidDevApiBaseUrl").get()

/** Боевой бэкенд. Подставляется в релиз, если API_BASE_URL не задан явно. */
val PROD_API_BASE_URL = providers.gradleProperty("sarqyt.productionApiBaseUrl").get()

// Конфиг подписи релиза: keystore.properties рядом с проектом либо env-переменные в CI.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val releaseStoreFile = System.getenv("RELEASE_STORE_FILE") ?: keystoreProps.getProperty("storeFile")
val releaseStorePassword = System.getenv("RELEASE_STORE_PASSWORD") ?: keystoreProps.getProperty("storePassword")
val releaseKeyAlias = System.getenv("RELEASE_KEY_ALIAS") ?: keystoreProps.getProperty("keyAlias")
val releaseKeyPassword = System.getenv("RELEASE_KEY_PASSWORD") ?: keystoreProps.getProperty("keyPassword")
val hasReleaseSigning = releaseStoreFile != null && rootProject.file(releaseStoreFile).exists()

android {
    namespace = "com.sarqyt.android"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.sarqytapp"
        minSdk = 26
        targetSdk = 36
        versionCode = 26
        versionName = "1.2.1"

        // Ключ Google Maps: из env (CI) или local.properties, иначе плейсхолдер
        manifestPlaceholders["MAPS_API_KEY"] = secret("MAPS_API_KEY") ?: "PLACEHOLDER"

        // Адрес бэкенда. Значение по умолчанию годится только для debug:
        // на эмуляторе хост-машина видна как 10.0.2.2. Релиз задаёт свой
        // адрес ниже и без него не собирается — см. buildTypes.release.
        buildConfigField(
            "String",
            "API_BASE_URL",
            "\"${secret("API_BASE_URL") ?: DEV_API_BASE_URL}\"",
        )

        // Ссылка на оплату Kaspi осталась для сборок без бэкенда;
        // при подключённом сервере платёж инициирует он сам.
        buildConfigField("String", "KASPI_PAY_URL", "\"${secret("KASPI_PAY_URL") ?: ""}\"")

        // Web Client ID Google для входа через Credential Manager:
        // GOOGLE_WEB_CLIENT_ID в local.properties или env CI. Пусто — кнопки нет.
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"${secret("GOOGLE_WEB_CLIENT_ID") ?: ""}\"")
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(releaseStoreFile!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            // Релиз ходит на боевой сервер. Раньше здесь молча оставался
            // дефолт из defaultConfig — адрес эмулятора, — и собранный
            // из CI бандл не видел бэкенда вообще: приложение в Play
            // стучалось в 10.0.2.2 и показывало ошибку сети на старте.
            //
            // Отдельное имя, а не API_BASE_URL: тем управляют debug-сборки
            // и локальная разработка, где адрес намеренно http. Общая
            // переменная означала бы, что настроенный на локальный сервер
            // ноутбук не может собрать релиз вовсе.
            val releaseApi = secret("RELEASE_API_BASE_URL") ?: PROD_API_BASE_URL
            require(releaseApi.startsWith("https://")) {
                "RELEASE_API_BASE_URL должен быть https, получено: $releaseApi. " +
                    "minSdk 26 запрещает cleartext, и запросы просто не уйдут."
            }
            buildConfigField("String", "API_BASE_URL", "\"$releaseApi\"")

            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Без ключа собираем неподписанный AAB — лучше, чем подписать debug-ключом,
            // который Play всё равно отклонит.
            signingConfig = if (hasReleaseSigning) signingConfigs.getByName("release") else null
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

// Экраны, ViewModel, хранилище, карта и QR теперь целиком в :shared —
// здесь остаётся только то, что нужно самой Activity.
dependencies {
    implementation(project(":shared"))

    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.splashscreen)
    // Ставит baseline-профиль на устройствах до Android 12, где система
    // сама этого не делает.
    implementation(libs.androidx.profileinstaller)

    // Профиль записывает отдельный модуль; сюда попадает его результат.
    baselineProfile(project(":baselineprofile"))

    debugImplementation(libs.androidx.compose.ui.tooling)
}
