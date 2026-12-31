// Standalone build: the Android app never sees it, and it never changes the Android modules.
// From the repo root: ./gradlew -p desktop run | test | packageExe
pluginManagement {
  repositories {
    google()
    gradlePluginPortal()
    mavenCentral()
  }
}

dependencyResolutionManagement {
  repositories {
    google()
    mavenCentral()
    maven { setUrl("https://jitpack.io") }
  }
  versionCatalogs { create("libs") { from(files("../gradle/libs.versions.toml")) } }
}

rootProject.name = "spectralssic-desktop"
