plugins {
    id("fabric-loom") version "1.19.7"
}

version = property("mod_version") as String
group = property("maven_group") as String

base {
    archivesName.set(property("archives_base_name") as String)
}

// bep.accesswidener is the mod's runtime widener (intermediary namespace, kept byte-identical
// to the released artifact). Loom needs the widener in the project mapping namespace, so
// bep.build.accesswidener carries the same directives translated to Yarn names.
loom {
    accessWidenerPath.set(file("bep.build.accesswidener"))
}

repositories {
    mavenCentral()
    maven {
        name = "meteor-snapshots"
        url = uri("https://maven.meteordev.org/snapshots")
    }
    maven {
        name = "meteor-releases"
        url = uri("https://maven.meteordev.org/releases")
    }
}

dependencies {
    minecraft("com.mojang:minecraft:${property("minecraft_version")}")
    mappings("net.fabricmc:yarn:${property("yarn_mappings")}:v2")

    modImplementation("net.fabricmc:fabric-loader:${property("loader_version")}")
    modImplementation("net.fabricmc.fabric-api:fabric-networking-api-v1:${property("fabric_networking_version")}")
    modImplementation("net.fabricmc.fabric-api:fabric-api-base:${property("fabric_api_base_version")}")
    modImplementation("meteordevelopment:meteor-client:${property("meteor_version")}")
    modImplementation("meteordevelopment:baritone:${property("baritone_version")}")

    // Optional/soft integrations referenced at compile time. These mods are not
    // published to a public maven, so the artifacts are kept in libs/.
    modCompileOnly(
        files(
            "libs/xaerominimap.jar",
            "libs/xaeroworldmap.jar",
            "libs/xaeroplus.jar",
            "libs/litematica.jar",
            "libs/malilib.jar"
        )
    )

    // Libraries nested into the release jar (fabric.mod.json "jars").
    modImplementation("net.lenni0451:LambdaEvents:2.4.2")
    include("net.lenni0451:LambdaEvents:2.4.2")
    modImplementation("com.github.ben-manes.caffeine:caffeine:3.2.0")
    include("com.github.ben-manes.caffeine:caffeine:3.2.0")
    implementation("com.github.oshi:oshi-core:6.8.3")
    include("com.github.oshi:oshi-core:6.8.3")
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
    withSourcesJar()
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(21)
}

// src/main/resources/bep.accesswidener is the widener shipped in the released artifact
// (intermediary namespace). remapJar re-reads the widener from the processed resources while
// it runs in the project namespace, so the build output gets the Yarn version; Loom translates
// it back to intermediary in the remapped jar.
tasks.processResources {
    val propertyMap = mapOf("version" to project.version)
    inputs.properties(propertyMap)
    filteringCharset = "UTF-8"
    filesMatching("fabric.mod.json") {
        expand(propertyMap)
    }
    exclude("bep.accesswidener")
    from("bep.build.accesswidener") {
        rename { "bep.accesswidener" }
    }
}
