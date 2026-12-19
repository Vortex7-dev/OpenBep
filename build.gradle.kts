import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import java.nio.file.FileSystems
import java.nio.file.Files
import org.gradle.api.tasks.bundling.AbstractArchiveTask

plugins {
    id("fabric-loom") version "1.19.7"
}

version = property("mod_version") as String
group = property("maven_group") as String

base {
    archivesName.set(property("archives_base_name") as String)
}

// The widener is written in Yarn names (namespace "named"); remapJar translates it to
// intermediary in the built jar.
loom {
    accessWidenerPath.set(file("src/main/resources/bep.accesswidener"))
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
}

java {
    // Compile on the JDK that runs Gradle (Loom 1.19.7 needs JDK 25 for that). options.release
    // below keeps the class files and the API at Java 21, as Minecraft 1.21.11 expects.
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
    withSourcesJar()
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(21)
    // Temporary during the multi-version port: list every error, not just the first 100.
    options.compilerArgs.addAll(listOf("-Xmaxerrs", "100000"))
}

tasks.processResources {
    val propertyMap = mapOf(
        "version" to project.version,
        "mc_version" to project.property("minecraft_version") as String
    )
    inputs.properties(propertyMap)
    filteringCharset = "UTF-8"
    filesMatching("fabric.mod.json") {
        expand(propertyMap)
    }
}

// While nesting the "jars" entries, Loom rewrites fabric.mod.json as a single compact line
// (plain Gson, with HTML escaping such as \u003e). The content is equivalent, but the shipped
// file is hard to read, so it is re-formatted inside the remapped jar. Only the layout changes.
tasks.matching { it.name == "remapJar" }.configureEach {
    doLast {
        val jar = (this as AbstractArchiveTask).archiveFile.get().asFile.toPath()
        FileSystems.newFileSystem(jar).use { fs ->
            val entry = fs.getPath("fabric.mod.json")
            val time = Files.getLastModifiedTime(fs.getPath("META-INF/MANIFEST.MF"))
            val gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()
            val json = JsonParser.parseString(Files.readString(entry))
            Files.writeString(entry, gson.toJson(json) + "\n")
            Files.setLastModifiedTime(entry, time)
        }
    }
}
