import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import java.net.URI
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
}

val appVersion = "1.3.0"

kotlin {
    androidTarget {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    jvm("desktop")

    sourceSets {
        val desktopMain by getting

        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.ktor.server.core)
            implementation(libs.ktor.server.cio)
            implementation(libs.ktor.server.content.negotiation)
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.cio)
            implementation(libs.ktor.client.content.negotiation)
            implementation(libs.ktor.serialization.kotlinx.json)
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.core.ktx)
            implementation(libs.kotlinx.coroutines.android)
            implementation(libs.androidx.media3.exoplayer)
            implementation(libs.androidx.media3.session)
            implementation(libs.androidx.media3.ui)
            implementation(libs.androidx.work.runtime)
        }
        desktopMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.kotlinx.coroutines.swing)
            implementation(libs.vlcj)
            implementation(libs.jmdns)
            implementation(libs.jaudiotagger)
        }
    }
}

compose.resources {
    publicResClass = false
    packageOfResClass = "com.lcars.media.resources"
    generateResClass = always
}

// ── LCARS font ────────────────────────────────────────────────────────────────
// Antonio (SIL Open Font License) is downloaded from Google Fonts the first time you build,
// into src/commonMain/composeResources/font. Delete that folder to fetch it again.
val lcarsFontDir: File = layout.projectDirectory.dir("src/commonMain/composeResources/font").asFile
val downloadLcarsFont by tasks.registering {
    description = "Downloads the Antonio font used for the LCARS look"
    onlyIf { !File(lcarsFontDir, "antonio_bold.ttf").exists() }
    doLast {
        lcarsFontDir.mkdirs()
        val connection = URI("https://fonts.googleapis.com/css2?family=Antonio:wght@400;600;700")
            .toURL().openConnection()
        connection.setRequestProperty("User-Agent", "curl/8.4.0") // plain clients are served .ttf files
        val css: String = connection.getInputStream().use { stream -> String(stream.readBytes(), Charsets.UTF_8) }
        val names = mapOf("400" to "antonio_regular", "600" to "antonio_semibold", "700" to "antonio_bold")
        Regex("""font-weight:\s*(\d+);[^}]*?url\((https://[^)]+)\)\s*format\('truetype'\)""").findAll(css).forEach { m ->
            val name = names[m.groupValues[1]] ?: return@forEach
            URI(m.groupValues[2]).toURL().openStream().use { input ->
                File(lcarsFontDir, "$name.ttf").outputStream().use { input.copyTo(it) }
            }
        }
        names.values.forEach {
            if (!File(lcarsFontDir, "$it.ttf").exists()) {
                error("Could not download the Antonio font ($it.ttf). Check the internet connection and build again.")
            }
        }
    }
}
tasks.configureEach {
    if (name != "downloadLcarsFont" &&
        (name.contains("ComposeResources") || name.contains("ResourceAccessors") || name.contains("ComposeResClass"))
    ) {
        dependsOn(downloadLcarsFont)
    }
}

android {
    namespace = "com.lcars.media"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.lcars.media"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = appVersion
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/INDEX.LIST",
                "META-INF/DEPENDENCIES",
                "META-INF/io.netty.versions.properties",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
            )
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            // Signed with the debug key so the CI-built APK installs directly.
            // Replace with your own signing config before publishing to a store.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

compose.desktop {
    application {
        mainClass = "com.lcars.media.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Exe, TargetFormat.Msi)
            packageName = "LCARSMedia"
            packageVersion = appVersion
            description = "LCARS media player for music, podcasts, audiobooks and video"
            vendor = "LCARS Media"
            includeAllModules = true
            windows {
                iconFile.set(project.file("icons/lcars.ico"))
                menu = true
                menuGroup = "LCARS Media"
                shortcut = true
                dirChooser = true
                perUserInstall = true
                upgradeUuid = "6f7c2d0e-4b8a-4e51-9a63-1d2b5c7e9f10"
            }
        }
    }
}
