// 데이터·업데이트를 받을 GitHub 저장소 (소유자/이름)
val REPO = "fjklw/drone-jobs"

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// 버전: CI 가 태그(v1.2.3)에서 -PappVersion=1.2.3 으로 넘김. 로컬 빌드는 0.0.1
val appVersion = (findProperty("appVersion") as String?)?.removePrefix("v") ?: "0.0.1"
val appVersionCode = appVersion.split(".").map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
    .let { (it + listOf(0, 0, 0)).take(3) }
    .let { (major, minor, patch) -> major * 10000 + minor * 100 + patch }

// 릴리스 서명: 환경변수가 있을 때만 (CI). 없으면 서명 안 된 release 가 만들어짐
val keystorePath: String? = System.getenv("JOBS_KEYSTORE")

android {
    namespace = "io.github.fjklw.jobs"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.fjklw.jobs"   // 한 번 배포하면 바꾸지 말 것
        minSdk = 26
        targetSdk = 36   // Play 요구 수준. 37 은 Android 17 동작 변경 확인 후 올릴 것
        versionCode = appVersionCode
        versionName = appVersion

        // 데이터: 공개 저장소의 docs/jobs.json (raw 먼저, 안 되면 GitHub Pages). 저장소 이름은 맨 위 REPO
        buildConfigField("String", "DATA_URL", "\"https://raw.githubusercontent.com/$REPO/main/docs/jobs.json\"")
        buildConfigField("String", "DATA_URL_FALLBACK", "\"https://${REPO.substringBefore('/')}.github.io/${REPO.substringAfter('/')}/jobs.json\"")
        // 박람회 탭 데이터 (수집은 fjklw/exhibitation 저장소가 한다)
        buildConfigField("String", "EXPO_DATA_URL", "\"https://raw.githubusercontent.com/fjklw/exhibitation/main/docs/events.json\"")
        buildConfigField("String", "EXPO_DATA_URL_FALLBACK", "\"https://fjklw.github.io/exhibitation/events.json\"")
        buildConfigField("String", "RELEASES_API", "\"https://api.github.com/repos/$REPO/releases/latest\"")
    }

    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("JOBS_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("JOBS_KEY_ALIAS")
                keyPassword = System.getenv("JOBS_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // 휴대폰은 ARM 뿐 — 번역 엔진(libtranslate_jni.so, CPU 종류마다 12~17MB)을 x86 용까지 넣지 않게
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
            if (keystorePath != null) signingConfig = signingConfigs.getByName("release")
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.mlkit.translate)      // 해외 공고 제목·본문 기기 안 번역 (언어 모델은 처음 한 번 받음)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
}
