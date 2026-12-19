plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}

// 이 저장소는 OneDrive 폴더 안에 있음 → 동기화가 build/ 파일을 건드리면 빌드가 깨지므로
// Windows 로컬에서는 빌드 출력을 OneDrive 밖(%LOCALAPPDATA%\jobs-android-build)으로 보낸다. CI 에는 영향 없음
val outsideOneDrive = System.getenv("LOCALAPPDATA")?.takeIf { rootDir.absolutePath.contains("OneDrive", ignoreCase = true) }
if (outsideOneDrive != null) {
    allprojects {
        layout.buildDirectory.set(File("$outsideOneDrive/jobs-android-build/${project.name}"))
    }
}
