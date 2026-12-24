import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// jpackage 只能为当前系统打包：Windows 出 exe，macOS 出 dmg，Linux 出 deb。
// release 工作流只使用 createDistributable（app-image），这里主要是避免在 macOS/Linux 上
// 因为固定 Exe 格式而报错。
val hostOsName = System.getProperty("os.name").lowercase()

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.android.application)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    jvm("desktop")

    sourceSets {
        commonMain {
            kotlin.srcDir("build/generated/ksp/metadata/commonMain/kotlin")
            dependencies {
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.animation)
                implementation(compose.material3)
                implementation(compose.ui)
                implementation(compose.materialIconsExtended)
                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.kotlinx.datetime)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.androidx.room.runtime)
                implementation(libs.androidx.sqlite.bundled)
            }
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            // WebDAV 的 PROPFIND / MKCOL / MOVE 是自定义方法，HttpURLConnection 不支持
            implementation(libs.okhttp)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        val desktopMain by getting
        desktopMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.kotlinx.coroutines.swing)
        }
    }
}

dependencies {
    add("kspCommonMainMetadata", libs.androidx.room.compiler)
    add("kspAndroid", libs.androidx.room.compiler)
    add("kspDesktop", libs.androidx.room.compiler)
}

ksp {
    arg("room.generateKotlin", "true")
}

android {
    namespace = "io.github.yangwa85.watertick"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.yangwa85.watertick"
        minSdk = 26
        targetSdk = 35
        versionCode = 11
        versionName = "1.2.4"
    }

    // 统一调试签名入库：本地与 CI 构建签名一致，覆盖升级不丢数据
    signingConfigs {
        getByName("debug") {
            storeFile = rootProject.file("signing/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

compose.desktop {
    application {
        mainClass = "io.github.yangwa85.watertick.MainKt"
        // 运行时 JVM 参数：不设 Xmx 时 JVM 默认按物理内存 1/4 扩堆，
        // 在这种小工具上会白白占掉几百 MB 到 1GB。
        // 注意 gradle.properties 的 org.gradle.jvmargs 只影响构建进程，与这里无关。
        jvmArgs += listOf(
            "-Xms32m",
            // 堆上限从 384m 再降到 256m：水面动画已降频，小工具用不到更大堆
            "-Xmx256m",
            // SerialGC 没有 G1 的后台线程和 remembered set 开销，小堆更省
            "-XX:+UseSerialGC",
            // 空闲时主动把堆归还系统，久驻托盘时内存会回落而不是一直维持高位
            "-XX:MaxHeapFreeRatio=40",
            "-XX:MinHeapFreeRatio=15",
            "-XX:MaxMetaspaceSize=160m",
            "-XX:ReservedCodeCacheSize=48m",
            "-Xss512k",
            "-Dfile.encoding=UTF-8",
        )

        nativeDistributions {
            targetFormats(
                when {
                    hostOsName.contains("win") -> TargetFormat.Exe
                    hostOsName.contains("mac") || hostOsName.contains("darwin") -> TargetFormat.Dmg
                    else -> TargetFormat.Deb
                },
            )
            // 桌面端 HTTP 客户端使用 JDK 自带的 java.net.http
            modules("java.net.http")
            packageName = "WaterTick"
            packageVersion = "1.2.4"
            description = "WaterTick - Hydration Reminder and Tracker"
            vendor = "WaterTick"
            // 桌面端图标与安卓自适应图标同一套视觉：水色渐变底 + 半杯水
            when {
                hostOsName.contains("win") -> windows {
                    iconFile.set(project.file("icons/watertick.ico"))
                }
                hostOsName.contains("mac") || hostOsName.contains("darwin") -> macOS {
                    iconFile.set(project.file("icons/watertick.icns"))
                }
                else -> linux {
                    iconFile.set(project.file("src/desktopMain/resources/watertick.png"))
                }
            }
        }
    }
}
