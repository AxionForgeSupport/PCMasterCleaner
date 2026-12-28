import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.2.20"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.20"
    id("org.jetbrains.compose") version "1.9.0"
}

val appVersion = "2.5.2"
group = "com.erick.pcmc2"
version = appVersion

kotlin { jvmToolchain(21) }

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.foundation)
    implementation(compose.ui)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
    implementation("net.java.dev.jna:jna:5.14.0")
}

compose.desktop {
    application {
        mainClass = "com.erick.pcmc2.ShellKt"
        // Ligero: poca memoria, arranque rápido.
        jvmArgs += listOf("-Xms48m", "-Xmx384m", "-XX:+UseSerialGC", "-Xshare:auto")
        nativeDistributions {
            targetFormats(TargetFormat.Exe)
            packageName = "PC Master Cleaner"
            packageVersion = appVersion
            vendor = "Erick"
            windows {
                menuGroup = "PC Master Cleaner"
                iconFile.set(project.file("src/main/resources/icon.ico"))
            }
            modules("java.management", "jdk.management", "java.prefs", "jdk.unsupported")
        }
        buildTypes.release.proguard { isEnabled.set(false) }
    }
}
