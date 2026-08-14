# Правила R8 для релизной сборки Sarqyt App.
# minifyEnabled + shrinkResources включены в build.gradle.kts.

# --- Отладка креша в проде: без этого стектрейсы в Play Console нечитаемы ---
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# --- kotlinx.serialization ---
# Сериализаторы генерируются в companion/`$serializer` и ищутся рефлексией.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers @kotlinx.serialization.Serializable class ** {
    *** Companion;
    *** INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1>$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.sarqyt.**$$serializer { *; }

# --- Модели shared-модуля: имена полей завязаны на JSON будущего бэкенда ---
-keep class com.sarqyt.model.** { *; }

# --- Ktor / корутины ---
-dontwarn kotlinx.coroutines.**
-dontwarn io.ktor.**
-keep class io.ktor.client.engine.android.** { *; }
# Ktor тянет slf4j, которого нет в рантайме Android
-dontwarn org.slf4j.**

# --- Google Maps Compose ---
-dontwarn com.google.android.gms.**

# --- Compose ---
# R8 сам справляется с Compose, но лямбды в стектрейсах читаются лучше так:
-keepclassmembers class ** {
    @androidx.compose.runtime.Composable <methods>;
}
