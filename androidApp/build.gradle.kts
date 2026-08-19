import java.util.Properties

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
        versionCode = 2
        versionName = "1.1.0"

        // Ключ Google Maps: из env (CI) или local.properties, иначе плейсхолдер
        manifestPlaceholders["MAPS_API_KEY"] = secret("MAPS_API_KEY") ?: "PLACEHOLDER"

        // Адрес бэкенда. На эмуляторе хост-машина видна как 10.0.2.2.
        buildConfigField(
            "String",
            "API_BASE_URL",
            "\"${secret("API_BASE_URL") ?: "http://10.0.2.2:8080"}\"",
        )

        // Ссылка на оплату Kaspi осталась для сборок без бэкенда;
        // при подключённом сервере платёж инициирует он сам.
        buildConfigField("String", "KASPI_PAY_URL", "\"${secret("KASPI_PAY_URL") ?: ""}\"")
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

    kotlinOptions {
        jvmTarget = "17"
    }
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
