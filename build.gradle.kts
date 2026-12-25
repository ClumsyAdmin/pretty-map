plugins {
    `java-library`
    id("livemap-conventions")
    id("com.gradleup.shadow")
    id("livemap-shared-relocation")
    alias(libs.plugins.run.paper)
}

dependencies {
    compileOnly(libs.paper.api)
    implementation(libs.configurate.yaml)
    // compileOnly is not on the test runtime classpath; a test touching Adventure or Bukkit
    // types fails at discovery without this.
    testImplementation(libs.paper.api)
}

tasks {
    build {
        dependsOn(shadowJar)
    }

    // The shaded jar takes the plain name, so the thin jar moves out of the way.
    jar {
        archiveClassifier = "unshaded"
    }

    shadowJar {
        archiveClassifier = ""
        // Relocations live in livemap-shared-relocation.
        mergeServiceFiles()
    }

    processResources {
        val projectVersion = version
        // Declared as an input so a version change re-expands the descriptor.
        inputs.property("version", projectVersion)
        filesMatching("paper-plugin.yml") {
            expand("version" to projectVersion)
        }
    }

    test {
        maxHeapSize = "3g"
        providers.environmentVariable("LIVEMAP_PROFILE").orNull?.let { jvmArgs("-XX:StartFlightRecording=filename=$it,settings=profile") }
    }

    runServer {
        minecraftVersion(libs.versions.minecraft.get())
    }
}
