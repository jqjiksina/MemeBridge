// 根目录 build.gradle.kts
plugins {
    // 直接指定版本号，确保 Gradle 能明确解析到 AGP
    id("com.android.application") version "8.5.2" apply false
    id("org.jetbrains.kotlin.android") version "1.9.24" apply false
}
