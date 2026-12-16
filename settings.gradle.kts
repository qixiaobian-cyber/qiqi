pluginManagement {
    repositories {
        maven { url = uri("${System.getProperty("user.home")}/.gradle/offline-repo") }
        maven { url = uri("https://maven.aliyun.com/repository/google") }
        maven { url = uri("https://maven.aliyun.com/repository/central") }
        maven { url = uri("https://maven.aliyun.com/repository/gradle-plugin") }
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // 容器内预置的离线仓库，含真实 aar/jar 产物
        maven { url = uri("${System.getProperty("user.home")}/.gradle/offline-repo") }
        maven { url = uri("https://maven.aliyun.com/repository/google") }
        maven { url = uri("https://maven.aliyun.com/repository/central") }
        google()
        mavenCentral()
    }
}

rootProject.name = "QiQi"

include(":app")
include(":agent-core")
include(":provider")
include(":tools")
include(":device")
include(":mcp")
include(":skill")
include(":memory")
include(":sandbox")
