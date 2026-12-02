import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    androidTarget {
        @OptIn(ExperimentalKotlinGradlePluginApi::class)
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    // iosX64 — симулятор на Intel-маках, iosSimulatorArm64 — на Apple Silicon,
    // iosArm64 — реальное устройство. Все три дают один фреймворк Shared.
    listOf(iosX64(), iosArm64(), iosSimulatorArm64()).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "Shared"
            // Статическая линковка: Xcode не нужно отдельно встраивать
            // динамический фреймворк в бандл.
            isStatic = true
        }
    }

    sourceSets {
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
        commonMain.dependencies {
            // Модели и контракт API общие с сервером и сайтом.
            api(project(":core"))

            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(compose.components.resources)

            implementation(libs.lifecycle.viewmodel.compose)
            implementation(libs.lifecycle.runtime.compose)

            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.content.negotiation)
            implementation(libs.ktor.serialization.kotlinx.json)

            implementation(libs.coil3.compose)
            implementation(libs.coil3.network.ktor2)

            implementation(libs.datastore.preferences.core)
            implementation(libs.okio)
        }

        androidMain.dependencies {
            implementation("com.google.firebase:firebase-messaging:25.1.3")
            implementation(libs.ktor.client.android)
            implementation(libs.kotlinx.coroutines.android)
            // Карта и QR есть только здесь — на iOS их заменяют
            // MapKit и CoreImage в iosMain.
            implementation(libs.maps.compose)
            implementation(libs.play.services.maps)
            implementation(libs.zxing.core)
            implementation(libs.zxing.embedded)
            // Кто привёл человека в приложение: код доезжает из Play
            // вместе с установкой (см. referral/Referrals.android.kt).
            implementation(libs.install.referrer)
            implementation(libs.androidx.activity.compose)
            // Вход через Google: системная шторка выбора аккаунта.
            implementation("androidx.credentials:credentials:1.5.0")
            implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
            implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
        }

        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
    }
}

android {
    namespace = "com.sarqyt.shared"
    compileSdk = 36
    defaultConfig {
        minSdk = 26
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
