// OpenBep is a multi-version Fabric mod: every supported Minecraft target is its own
// subproject (see settings.gradle.kts). The shared build logic lives in
// gradle/openbep.gradle.kts and each version module applies it, so all targets stay in
// sync from one place.

plugins {
    id("fabric-loom") version "1.19.7" apply false
    id("net.fabricmc.fabric-loom") version "1.19.7" apply false
}

val versionModules = listOf("v1_21_11", "v1_21_8", "v1_21_5", "v1_21_4", "v26_2", "v26_3")

// Every target's build, or one with `./gradlew :v1_21_8:build`.
tasks.register("buildAll") {
    group = "build"
    description = "Builds every supported Minecraft target."
    dependsOn(versionModules.map { "$it:build" })
}
