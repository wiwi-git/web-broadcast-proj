// AGP 9는 Android 모듈의 Kotlin을 스스로 컴파일한다(kotlin-android 플러그인을 쓰지 않는다)
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
