import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
  id("org.jetbrains.kotlin.jvm") version libs.versions.kotlin.get()
  id("org.jetbrains.kotlin.plugin.serialization") version libs.versions.kotlin.get()
  id("org.jetbrains.kotlin.plugin.compose") version libs.versions.kotlin.get()
  id("org.jetbrains.compose") version "1.11.1"
}

kotlin { jvmToolchain(21) }

// The YouTube Music client, lyrics providers, metadata helpers and sound effects are compiled straight from the
// Android project's sources, so a fix there reaches the desktop app too.
sourceSets.main {
  listOf("innertube", "metadata", "lrclib", "simpmusic", "youlyplus", "dsp-core").forEach {
    kotlin.srcDir("../$it/src/main/kotlin")
  }
}

val javacppVersion = "1.5.14"
val ffmpegVersion = "8.1.2-1.5.14"

dependencies {
  implementation(compose.desktop.currentOs)
  implementation(compose.material3)
  implementation(compose.components.resources)
  implementation(libs.coil)
  implementation(libs.coil.network.okhttp)
  implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.11.0")
  implementation("net.java.dev.jna:jna:5.17.0")

  implementation(libs.ktor.client.core)
  implementation(libs.ktor.client.okhttp)
  implementation(libs.ktor.client.cio)
  implementation(libs.ktor.client.content.negotiation)
  implementation(libs.ktor.serialization.json)
  implementation(libs.ktor.client.encoding)
  implementation(libs.brotli)
  implementation(libs.newpipeextractor) {
    exclude(group = "com.google.protobuf", module = "protobuf-java")
  }
  implementation(libs.pipepipe.extractor) {
    exclude(group = "com.google.protobuf", module = "protobuf-java")
  }
  implementation("com.github.TeamNewPipe:nanojson:${libs.versions.nanojson.get()}")
  implementation("com.github.MetrolistGroup.innertubex:innertubex-desktop:v0.7.0")

  // Audio decoding (AAC and Opus). Only the Windows natives are pulled in.
  implementation("org.bytedeco:javacv:$javacppVersion") { isTransitive = false }
  implementation("org.bytedeco:javacpp:$javacppVersion")
  implementation("org.bytedeco:ffmpeg:$ffmpegVersion")
  runtimeOnly("org.bytedeco:javacpp:$javacppVersion:windows-x86_64")
  runtimeOnly("org.bytedeco:ffmpeg:$ffmpegVersion:windows-x86_64")
  runtimeOnly("org.slf4j:slf4j-nop:2.0.17")

  testImplementation(libs.junit)
}

compose.resources { packageOfResClass = "spectralssic.desktop.resources" }

compose.desktop {
  application {
    mainClass = "spectralssic.desktop.MainKt"
    jvmArgs("-Xmx512m", "-Dfile.encoding=UTF-8")
    nativeDistributions {
      targetFormats(TargetFormat.Exe)
      packageName = "Spectralssic"
      packageVersion = "1.2.0"
      description = "Spectralssic para Windows"
      vendor = "Spectralssic"
      licenseFile.set(file("../LICENSE"))
      // Loaded by name, so jlink cannot see them: HTTPS needs crypto.ec, Spanish dates localedata.
      modules("java.instrument", "java.management", "java.naming", "java.net.http")
      modules("jdk.crypto.ec", "jdk.dynalink", "jdk.localedata", "jdk.unsupported")
      windows {
        iconFile.set(file("icons/spectralssic.ico"))
        menuGroup = "Spectralssic"
        menu = true
        shortcut = true
        dirChooser = true
        perUserInstall = true
        // Never change it: it is how a newer installer recognizes and replaces this app.
        upgradeUuid = "6d0f2f0c-7f0b-4b0e-9b55-3f6a1c2f7e41"
      }
    }
  }
}
