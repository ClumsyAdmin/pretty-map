import org.gradle.api.artifacts.VersionCatalogsExtension

plugins {
    `java-library`
    id("prettymap-conventions")
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

repositories {
    maven("https://maven.enginehub.org/repo/")
}

dependencies {
    compileOnly(project(":"))
    compileOnly(libs.findLibrary("paper-api").get())
    compileOnly(libs.findLibrary("worldguard").get()) {
        exclude(group = "org.bukkit", module = "bukkit")
    }
    testImplementation(project(":"))
    testImplementation(libs.findLibrary("paper-api").get())
}

tasks.processResources {
    val projectVersion = version
    inputs.property("version", projectVersion)
    filesMatching("paper-plugin.yml") {
        expand("version" to projectVersion)
    }
}
