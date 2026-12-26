rootProject.name = "prettymap"

// Small plugins of their own that put things of other plugins on the map. They use PrettyMap's api like anybody else.
for (name in listOf("realty", "directions")) {
    include("prettymap-$name")
    project(":prettymap-$name").projectDir = file("modules/$name")
}
