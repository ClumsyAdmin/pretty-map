plugins {
    `java-library`
    `java-test-fixtures`
    id("prettymap-conventions")
    id("com.gradleup.shadow")
    id("prettymap-shared-relocation")
    id("prettymap-publish")
    alias(libs.plugins.run.paper)
}

/** A plugin that tries out the markers. It is never part of the shipped jar. */
val sample: SourceSet = sourceSets.create("sample") {
    compileClasspath += sourceSets.main.get().output
}

val modules: Configuration by configurations.creating {
    isCanBeConsumed = false
}

/** What other plugins compile against. */
val apiJar = tasks.register<Jar>("apiJar") {
    archiveBaseName = "prettymap-api"
    from(sourceSets.main.get().output)
    include("com/minecraftcitiesnetwork/prettymap/api/", "META-INF/LICENSE", "LICENSE")
    includeEmptyDirs = false
}

val apiSources = tasks.register<Jar>("apiSourcesJar") {
    archiveBaseName = "prettymap-api"
    archiveClassifier = "sources"
    from(sourceSets.main.get().allJava)
    include("com/minecraftcitiesnetwork/prettymap/api/", "META-INF/LICENSE", "LICENSE")
    includeEmptyDirs = false
}

publishing {
    publications {
        create<MavenPublication>("maven") {
            artifactId = "prettymap-api"
            artifact(apiJar)
            artifact(apiSources)
            pom {
                name = "PrettyMap API"
                description = "Puts markers of other plugins on the map of PrettyMap"
            }
        }
    }
}

dependencies {
    testFixturesCompileOnly(libs.annotations)
    listOf("players", "realty", "directions", "chunkyborder", "chestshop", "nexo").forEach { modules(project(":prettymap-$it", "moduleJar")) }
    "sampleCompileOnly"(libs.paper.api)
    compileOnly(libs.paper.api)
    // The server brings it along, for its own files
    compileOnly(libs.lz4)
    compileOnly(libs.log4j.core)
    testImplementation(libs.lz4)
    implementation(libs.configurate.yaml)
    implementation(libs.plugin.infrastructure)
    implementation(libs.jetty.server)
    implementation(libs.jetty.http2)
    implementation(libs.jetty.alpn)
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
        // Relocations live in prettymap-shared-relocation.
        mergeServiceFiles()
        // The server brings it along, and Jetty's messages have to arrive in the server's log
        dependencies {
            exclude(dependency("org.slf4j:slf4j-api"))
        }
    }

    /** One download for plugins/, with the module that most want first. The others lie beside it and do nothing. */
    val bundle = register<Zip>("bundle") {
        archiveClassifier = "with-players"
        val isPlayers = { file: File -> file.name.startsWith("prettymap-players-") }
        from(shadowJar)
        from(modules) {
            include { isPlayers(it.file) }
            into("PrettyMap/modules")
        }
        from(modules) {
            exclude { isPlayers(it.file) }
            into("PrettyMap/more-modules")
        }
    }

    build {
        dependsOn(bundle)
    }

    register<Jar>("sampleJar") {
        archiveBaseName = "marker-sample"
        from(sample.output)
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
        // Only tests that say so run side by side: those that draw many patches
        systemProperty("junit.jupiter.execution.parallel.enabled", true)
        systemProperty("junit.jupiter.execution.parallel.config.strategy", "fixed")
        systemProperty("junit.jupiter.execution.parallel.config.fixed.parallelism", 4)
        // More changes than a normal build tries: -Dprettymap.changes=500 -Dprettymap.rounds=200 -Dprettymap.seed=1
        listOf("changes", "rounds", "every", "seed").forEach { name ->
            providers.systemProperty("prettymap.$name").orNull?.let { systemProperty("prettymap.$name", it) }
        }
        providers.environmentVariable("PRETTYMAP_PROFILE").orNull?.let { jvmArgs("-XX:StartFlightRecording=filename=$it,settings=profile") }
    }

    /** Puts the modules into the test server, and leaves their settings alone. */
    val installModules = register<Sync>("installModules") {
        from(modules)
        into(layout.projectDirectory.dir("run/plugins/PrettyMap/modules"))
        preserve {
            include("**")
            exclude("*.jar")
        }
    }

    runServer {
        dependsOn(installModules)
        minecraftVersion(libs.versions.minecraft.get())
    }
}
