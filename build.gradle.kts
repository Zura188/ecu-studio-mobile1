// Versi plugin dipilih dari rilis stabil yang sudah lama beredar supaya build CI andal.
// AGP 8.9.1 + Gradle 8.11.1 adalah kombinasi minimum untuk compileSdk/targetSdk 36 (Android 16).
// Menaikkan versi boleh, tetapi uji ulang dengan `./gradlew :core:test :app:assembleDebug`.
plugins {
    id("com.android.application") version "8.9.1" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.jvm") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
    id("com.google.devtools.ksp") version "2.0.21-1.0.28" apply false
}
