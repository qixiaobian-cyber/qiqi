plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    packaging {
        jniLibs {
            // proot 与 loader 是完整可执行文件，不是真的共享库。
            // AGP 默认会 strip 它们，strip 后就跑不了了。
            keepDebugSymbols += listOf("**/libproot.so", "**/libproot-loader.so")
            useLegacyPackaging = true
        }
    }

    androidResources {
        // proot 与 glibc 运行库必须原样打包，压缩后无法执行
        noCompress += listOf("proot", "so.6", "so.1", "so.2")
    }

    namespace = "com.qiqi.agent"
    compileSdk = 36
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "com.qiqi.agent"
        minSdk = 26
        targetSdk = 36
        versionCode = 257
        versionName = "1.13.81"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }

    sourceSets["main"].kotlin.srcDir("src/main/kotlin")
}

dependencies {
    implementation(project(":agent-core"))
    implementation(project(":provider"))
    implementation(project(":tools"))
    implementation(project(":device"))
    implementation(project(":mcp"))
    implementation(project(":skill"))
    implementation(project(":memory"))
    implementation(project(":sandbox"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.savedstate)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.security.crypto)
    implementation(libs.okhttp)
    implementation(libs.zxing.core)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.haze)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

/**
 * proot 的构建期探测（GNUmakefile 从 stdin 编译）在交叉编译时会把
 * HAVE_PROCESS_VM 判成不支持，proot 于是退回逐字 PTRACE_POKEDATA，
 * 在 Android 上 execve 会失败并报 Bad address。这里检查打包的 so 的
 * 动态符号表是否真的引用了 process_vm_writev，缺了就直接让构建失败。
 */
val verifyProotBinary by tasks.registering {
    val jniDir = layout.projectDirectory.dir("src/main/jniLibs/arm64-v8a")
    inputs.dir(jniDir)
    doLast {
        val proot = jniDir.file("libproot.so").asFile
        require(proot.isFile) { "缺少 ${proot.path}" }
        val loader = jniDir.file("libproot-loader.so").asFile
        require(loader.isFile) { "缺少 ${loader.path}" }

        val buf = proot.readBytes()
        require(dynstrContains(buf, "process_vm_writev")) {
            "libproot.so 的动态符号表里没有 process_vm_writev：" +
                "build.h 缺 HAVE_PROCESS_VM，proot 会退回 PTRACE_POKEDATA，" +
                "在 Android 上必然报 Bad address。重新编译前先删掉 .check_*.res"
        }
    }
}

/** 判断字符串是否出现在 ELF 的 .dynstr 里（只看动态字符串表，不扫全文件）。 */
fun dynstrContains(buf: ByteArray, needle: String): Boolean {
    fun u16(at: Int) = (buf[at].toInt() and 0xFF) or ((buf[at + 1].toInt() and 0xFF) shl 8)
    fun u32(at: Int) = u16(at) or (u16(at + 2) shl 16)
    fun u64(at: Int) = (u32(at).toLong() and 0xFFFFFFFFL) or (u32(at + 4).toLong() shl 32)

    if (buf.size < 64) return false
    val phoff = u64(0x20)
    val phentsize = u16(0x36)
    val phnum = u16(0x38)

    var dynOff = -1L
    var dynSize = 0L
    val loads = mutableListOf<Triple<Long, Long, Long>>() // off, vaddr, filesz
    for (i in 0 until phnum) {
        val o = (phoff + i.toLong() * phentsize).toInt()
        if (o + 56 > buf.size) break
        when (u32(o)) {
            2 -> { dynOff = u64(o + 8); dynSize = u64(o + 32) }
            1 -> loads += Triple(u64(o + 8), u64(o + 16), u64(o + 32))
        }
    }
    if (dynOff < 0 || dynSize <= 0) return false

    var strtab = 0L
    var strsz = 0L
    var p = dynOff.toInt()
    val end = (dynOff + dynSize).toInt()
    while (p + 16 <= end && p + 16 <= buf.size) {
        val tag = u64(p)
        val value = u64(p + 8)
        if (tag == 0L) break
        if (tag == 5L) strtab = value
        if (tag == 10L) strsz = value
        p += 16
    }
    if (strtab == 0L || strsz <= 0L) return false

    for ((off, vaddr, filesz) in loads) {
        if (strtab >= vaddr && strtab < vaddr + filesz) {
            val start = (off + (strtab - vaddr)).toInt()
            val stop = (start + strsz).toInt().coerceAtMost(buf.size)
            if (start < 0 || start >= stop) return false
            return String(buf, start, stop - start, Charsets.ISO_8859_1).contains(needle)
        }
    }
    return false
}

tasks.named("preBuild") { dependsOn(verifyProotBinary) }
