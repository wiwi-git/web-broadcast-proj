plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.duse.live.controllers"
    compileSdk = 36
    defaultConfig { minSdk = 24 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
}

dependencies {
    api(project(":domain"))
    // 화면 상태(mutableStateOf)에만 쓴다. 그리는 것(ui, material)은 app에만 있다
    api(platform(libs.compose.bom))
    api(libs.compose.runtime)
    implementation(libs.kotlinx.coroutines.core)
    coreLibraryDesugaring(libs.desugar)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
