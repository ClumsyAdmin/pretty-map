rootProject.name = "livemap"

// Small plugins of their own that put things of other plugins on the map. They use LiveMap's api like anybody else.
for (name in listOf("realty", "directions")) {
    include("livemap-$name")
    project(":livemap-$name").projectDir = file("modules/$name")
}
