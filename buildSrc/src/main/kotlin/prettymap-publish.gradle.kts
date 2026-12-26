plugins {
    `java-library`
    `maven-publish`
}

// Only what other plugins compile against is published, never the plugin itself.
publishing {
    repositories {
        maven {
            // The workflow passes the full address, with /snapshots or /releases. Without one, publishing fails
            // instead of going somewhere unintended.
            name = "deploy"
            url = uri(providers.gradleProperty("deployUrl").getOrElse("https://example.invalid"))
            credentials {
                username = providers.gradleProperty("deployUsername").orNull
                password = providers.gradleProperty("deployPassword").orNull
            }
        }
    }
    publications.withType<MavenPublication>().configureEach {
        pom {
            url = "https://github.com/MCCitiesNetwork/pretty-map"
            licenses {
                license {
                    name = "GPL-3.0-only"
                    url = "https://www.gnu.org/licenses/gpl-3.0.txt"
                }
            }
            organization {
                name = "MCCitiesNetwork"
                url = "https://github.com/MCCitiesNetwork"
            }
            scm {
                connection = "scm:git:https://github.com/MCCitiesNetwork/pretty-map.git"
                developerConnection = "scm:git:ssh://git@github.com/MCCitiesNetwork/pretty-map.git"
                url = "https://github.com/MCCitiesNetwork/pretty-map"
            }
        }
    }
}
