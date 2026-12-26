plugins {
    id("com.gradleup.shadow")
}

// Every package the plugin shades is relocated here and nowhere else, so another plugin shipping
// a different version cannot clash. Feature modules apply this same convention, so their
// references land where the plugin put the classes. Add a package here when the plugin starts
// shading a new library.
val prefix = "com.minecraftcitiesnetwork.prettymap.libraries"

tasks.named<com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar>("shadowJar") {
    listOf(
        "com.minecraftcitiesnetwork.pluginInfrastructure",
        "org.spongepowered",
        "io.leangen.geantyref",
        "org.yaml",
        "org.eclipse.jetty",
    ).forEach {
        relocate(it, "$prefix.$it")
    }
}
