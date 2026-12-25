# LiveMap

Paper plugin, Java 25, Minecraft 26.3, one Gradle project. Package `com.minecraftcitiesnetwork.livemap`.

- `./gradlew build` builds, tests and checks the style. The jar is `build/libs/livemap-<version>.jar`.
- `anvil` reads region files, `city` finds out what can be seen, `shape` reads models and textures, `store` writes the
  files, `build` is the thread that keeps them up to date, `web` serves them. The page is in `src/main/resources/web`.
- Only `LiveMapPlugin`, `player` and `command` may use Bukkit. Everything else runs and tests without a server.
- `KnownCityTest` and `KnownShapesTest` compare with a map made by other means. They run only when `LIVEMAP_KNOWN` and
  `LIVEMAP_WORLD` name its folders.
- Kinds of block keep their numbers for good (`blocks.txt`): pieces on disk use them. Raise `ChunkLedger.FORMAT` when
  the format of pieces changes.
- `docs/map-format.md` describes every file of the map. Change it together with `PieceWriter` and `web/piece.js`.
- The page starts in `web/view.js`, which puts the parts together. List every new part in `index.html`, or it loads late.
- `choose.js` decides which pieces are drawn, `pieces.js` fetches only those and then what lies around the picture, and
  `fade.js` lets fine pieces replace rough ones. `sharpness.js` picks how much detail a computer gets.
- The page sleeps while nothing changes. Call `touch()` when the picture is another one, `wake()` when it may soon be.
- Memory: give large arrays back with `free()` when done. Shaders hand as little as possible from corners to pixels,
  since the graphics chip keeps that for millions of corners. Upload a texture in one call.
- `mesher.js` runs in workers and turns pieces into faces with `mesh-blocks.js`, `mesh-cells.js` and `mesh-ground.js`.
- `DrawingSpeed` times each step of drawing. It runs only when `LIVEMAP_SPEED` is set as well.
- Never commit textures, models or worlds.
