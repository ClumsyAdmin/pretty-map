plugins {
    id("prettymap-module")
}

repositories {
    maven("https://repo.olziedev.com") {
        content { includeGroup("com.olziedev") }
    }
}

dependencies {
    compileOnly(libs.playerwarps) { isTransitive = false }
}
