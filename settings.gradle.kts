pluginManagement {
    repositories {
        maven {
            name = "fabric"
            url = uri("https://maven.fabricmc.net/")
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

rootProject.name = "OpenBep"

// One Gradle subproject per supported Minecraft target. Every target compiles the
// shared sources in src/common/shared and src/common/<track> (one track per mapping
// family) plus its own src overrides in <module>/src/main. Build one with e.g.
//   ./gradlew :v1_21_8:build
// or every supported target with
//   ./gradlew buildAll
include("v1_21_11", "v1_21_8", "v1_21_5", "v1_21_4", "v26_2", "v26_3")
