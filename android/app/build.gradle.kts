plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// versionCode = 주 × 10000 + 부 × 100 + 수 (0.2.0 → 200). Dioxus판(0.1.9 = 109)과 같은 규칙이라 업데이트로 이어진다
val appVersion = "0.2.0"
val appVersionCode = appVersion.split(".").map(String::toInt).let { (major, minor, patch) -> major * 10000 + minor * 100 + patch }

// 서버 주소. 디버그 기본값은 개발 PC의 로컬 서버(에뮬레이터에서 10.0.2.2), 릴리스는 운영 서버다.
// 디버그 앱으로 운영 서버를 볼 때는 -Pduse.server=https://live.duse.dev 를 붙인다
val productionServer = "https://live.duse.dev"
val server = providers.gradleProperty("duse.server").orNull?.trimEnd('/')

fun com.android.build.api.dsl.VariantDimension.origins(api: String, hls: String, whip: String, web: String) {
    buildConfigField("String", "API_ORIGIN", "\"$api\"")
    buildConfigField("String", "HLS_ORIGIN", "\"$hls\"")
    buildConfigField("String", "WHIP_ORIGIN", "\"$whip\"")
    buildConfigField("String", "WEB_ORIGIN", "\"$web\"")
}

android {
    namespace = "dev.duse.live.app"
    compileSdk = 36

    defaultConfig {
        // 원스토어에 올린 패키지 이름. 바꿀 수 없다
        applicationId = "dev.duse.live.app"
        minSdk = 24
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersion
        // 지금 스토어판과 같이 64비트 ARM만 넣는다 (.scratch/android-store/issues/04)
        ndk { abiFilters += "arm64-v8a" }
    }

    buildTypes {
        debug {
            // 스토어판을 지우지 않고 나란히 설치한다
            applicationIdSuffix = ".debug"
            if (server != null) {
                origins(server, "$server/hls", "$server/whip", server)
            } else {
                origins("http://10.0.2.2:8180", "http://10.0.2.2:8888", "http://10.0.2.2:8889", "http://10.0.2.2:5173")
            }
        }
        release {
            val target = server ?: productionServer
            origins(target, "$target/hls", "$target/whip", target)
            isMinifyEnabled = true
            isShrinkResources = true
            // 서명은 scripts/release.sh가 업로드 키로 한다. 키 정보는 빌드 파일에 적지 않는다
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // minSdk 24에서 java.time을 쓴다
        isCoreLibraryDesugaringEnabled = true
    }
}

dependencies {
    implementation(project(":controllers"))
    implementation(project(":data"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.hls)
    implementation(libs.media3.ui)
    implementation(libs.coil.compose)
    implementation(libs.coil.okhttp)
    implementation(libs.webrtc)
    coreLibraryDesugaring(libs.desugar)
    testImplementation(libs.junit)
}
