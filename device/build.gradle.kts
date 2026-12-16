plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.qiqi.agent.device"
    compileSdk = 36
    buildToolsVersion = "35.0.0"

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    sourceSets["main"].kotlin.srcDir("src/main/kotlin")
}

dependencies {
    api(project(":agent-core"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    // 权限检查用 ContextCompat，不在库里重复写 Build.VERSION 判断
    implementation("androidx.core:core-ktx:1.15.0")

    testImplementation(libs.junit)
}

// device 是 Android 库，单元测试跑在 JVM 上，需要这些来解析 android.* 类型
android {
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}
