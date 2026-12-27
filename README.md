# PrettyMap

A 3D web map of a Minecraft world, for Paper. One jar, no database and no other program. How it does next to BlueMap, squaremap, Pl3xMap and dynmap is [further down](#compared-with-other-maps).

## Install

PrettyMap needs Paper 26.3 and Java 25. All jars are on the [releases page](https://github.com/MCCitiesNetwork/pretty-map/releases).

1. Put `prettymap-<version>.jar` into `plugins/` and start the server once.
2. Open `plugins/PrettyMap/settings.yml`. Set the worlds with their middle and radius, and set `accept-mojang-download` to `true`. The map needs Minecraft's textures. They belong to Mojang and are not in this plugin, so your server downloads its own copy.
3. Put the [modules](#modules) you want into `plugins/PrettyMap/modules/`, such as the one that shows players.
4. Restart the server. The map is on port 8110 and fills up from the middle outwards.
5. Give it https, with Cloudflare, your own web server or your own certificate: [docs/https.md](docs/https.md). The map loads faster then, and Safari runs it several times slower without.
6. Set `link` in `settings.yml` to the address of your map. `/map` then gives players a link to it.

`resource-packs` takes your own packs. For Nexo, take the [module](#modules) `prettymap-nexo`, which follows its pack by itself. Check that you may show their textures on a website.

## Several worlds

`worlds` in `settings.yml` lists what is on the map. The page then has a switch between them, and opens with the first one. The Nether is drawn without its roof.

A file from before there was a list still works, and its map stays as it is. When you change to the list, put the world you already have first.

## Search

People can search for players, for the names of markers in all layers of the open world, also in those that are switched off, and for coordinates such as `120 -40`.

The map shows the coordinates under the mouse, and on a phone those in the middle of the map. A click there copies them. A right-click on the map offers the coordinates of that place, and a click on a player or a marker shows theirs.

## How the map opens

In `settings.yml` each world can have a `start`: the place in the middle, how many blocks the window shows, and whether the view is flat, angled or 3D, which looks along the streets. Without it the whole world is shown from above. `icon-names` says whether the names of icons always show, or only under the mouse, and `icon-names-side` on which side of the icon.

## As a globe

A world can curve into a ball when somebody zooms far out, with everything on it: names, lines, areas and players. Up close it is as flat as ever. It is off until you set `globe` for a world in `settings.yml`:

- `part` puts the land on one side of the ball, with sea all around. This suits any world.
- `whole` wraps the map right around the ball, west to east and pole to pole. This is for maps of the whole Earth or another planet. Give those `radius` and `radius-z`, which make the map a rectangle, best twice as wide as long.

```yaml
worlds:
  - world: earth
    title: Earth
    middle-x: 0
    middle-z: 0
    radius: 16000
    radius-z: 8000
    globe: whole
```

Visitors who prefer a flat map can switch the globe off under Layers.

## Only from above

With `only-flat: true` in `settings.yml` nobody can tilt or turn the map, and its buttons for 2D and 3D are gone.

## Markers

Plugins can put points, lines and areas on the map, and `markers.yml` takes your own without a plugin. See [docs/markers.md](docs/markers.md).

## Modules

Players on the map and everything about other plugins are modules: small jars that go into `plugins/PrettyMap/modules/`. Take only those you want, and restart the server. A module whose plugin is missing says so in the log and does nothing.

| Jar | Needs | What it adds |
| --- | --- | --- |
| `prettymap-players` | | Players with their names and faces, the list of players, and `/prettymap hide` and `show` |
| `prettymap-realty` | Realty, WorldGuard | Plots for sale and plots for rent, both off at first. They say the price, never whose the plot is. With `other-plots: true` in its `config.yml` all other plots are there as well, also off at first, so that the search finds every plot. With `listing` in its `config.yml` each links to its page on your website |
| `prettymap-directions` | Directions, WorldGuard | Stations and bus stops, with the lines that stop there. Draw the lines themselves in `markers.yml` |
| `prettymap-chunkyborder` | Chunky, ChunkyBorder | The border of each world. Its name, colour, width and whether it is shown at first come from `map-options` in ChunkyBorder's `config.yml`. The map ends at the border, unless `show-beyond` in the module's `config.yml` is `true`. Give each world in `settings.yml` the middle and radius of its border, or there is empty sky around the land |
| `prettymap-chestshop` | ChestShop and Treasury of [hibernia-economy](https://github.com/ParadauxIO/hibernia-economy) | Every shop with its item, prices, stock and owner, off at first. The search finds an item in all shops and lists the cheapest first. Shops that their owner has hidden from `/find` are left out |
| `prettymap-nexo` | Nexo 1.31 | Furniture where it stands, with its colour, and lamps and doors as they are. Uses the resource pack that Nexo has made last, and changes the map when Nexo makes a new one, without a restart |

Settings of a module are in `plugins/PrettyMap/modules/<name>/config.yml`, and `/prettymap reload` reads them again.

A plot's new price or tenant shows within about a second. Every hour all plots are read again. A changed border shows at once too, and only the land where it was and where it is now is drawn again. All shops are read again every minute. Furniture shows in about half a second; lamps and doors that another plugin switches can take longer.

Modules use [plugin-infrastructure](https://github.com/MCCitiesNetwork/plugin-infrastructure). To write one, start from a folder in `modules/`. A plugin of its own can put markers on the map as well: [docs/markers.md](docs/markers.md).

## Commands

| Command | What it does | Permission |
| --- | --- | --- |
| `/prettymap` | Gives a link to the map | Everybody |
| `/prettymap status` | Says how much is left to draw and how many pages are open | `prettymap.admin` |
| `/prettymap redraw` | Draws everything again; the old map stays on show | `prettymap.admin` |
| `/prettymap reload` | Reads the title, the link, the drawing speed, the address, port and certificate, `markers.yml`, the icons and the settings of modules again; worlds, packs and aliases need a restart | `prettymap.admin` |
| `/prettymap hide` | Takes you off the map, also after a restart. Needs the module players | `prettymap.hide` |
| `/prettymap show` | Brings you back. Needs the module players | `prettymap.hide` |

`/map` does the same as `/prettymap`. `aliases` in `settings.yml` changes that name or adds more.

Operators have `prettymap.admin`, everybody has `prettymap.hide`.

## Players

With the module players, players are on the map of the world they are in, with their name and face. Spectators, invisible players, players hidden by a vanish plugin and those who used `/prettymap hide` are not. Without the module nobody is on it.

People can switch the players off for themselves under Layers. A player they follow stays on the map.

For the faces your server gets the skins of players on the map from `textures.minecraft.net`, once for each skin, and keeps the 8 x 8 dots of the face in `plugins/PrettyMap/modules/players/faces/`. The browsers of visitors only ever ask your server. `faces: false` in the module's `config.yml` turns this off.

## Compared with other maps

### Drawing the same city

One world, a circle of 6 km across with a large city, drawn from nothing on the same computer (Apple M4, Paper 26.3, 3 GB of memory for the server), in December 2026.

| | PrettyMap | BlueMap 5.31 | squaremap 1.4.4 |
| --- | --- | --- | --- |
| View | 3D | 3D | Flat |
| Time | 58 s | 1 h 16 min | 15 s |
| Processor time | 0.9 min | 153 min | 0.8 min |
| Space on disk | 52 MB | 2.2 GB | 16 MB |

- PrettyMap was allowed one whole processor core (`core-percent: 100`). Its default is half a core, which takes about twice as long. More cores make it faster: 200 took 29 s and 400 took 17 s.
- Right after drawing, PrettyMap's map takes 83 MB. It is packed to 52 MB while there is nothing to draw, which took another 0.3 min of processor time.
- BlueMap used its default of one thread. We measured it once, while other work ran on the computer, so its time would be somewhat shorter on a quiet one. Processor time is the fairer figure. The other two are the mean of two runs each on a quiet computer.
- squaremap used several cores, which is its default.
- Pl3xMap ran out of memory with 3 GB, and we did not try it with more. We did not measure dynmap.
- We measured this ourselves on one world. Yours will give other figures.

### What they do

| | PrettyMap | BlueMap | squaremap | Pl3xMap | dynmap |
| --- | --- | --- | --- | --- | --- |
| View | 3D, angled, flat, globe | 3D, flat, free flight | Flat | Flat | Flat, or angled pictures |
| A changed block shows | In less than a second | Each region file at most once a minute, by default | About a second after its picture is saved | Not checked | Live, no time stated |
| Players with faces | Yes, a module | Yes | Yes | Yes | Yes |
| Follow a player | Yes | Yes | Yes | Yes | Not checked |
| Search | Players, places, coordinates, items in shops with a module | Markers | No | No | Not checked |
| Markers from plugins | Yes | Yes | Yes | Yes | Yes |
| Runs on | Paper 26.3 | Paper, Folia, Spigot, Fabric, Forge, NeoForge, Sponge, or without a server | Paper, Fabric, NeoForge, Sponge | Paper, Spigot, Fabric | Paper, Spigot, Fabric, Forge |
| Stores the map in | Files | Files or SQL | Files | Files | Files, SQL or S3 |

The other columns come from each project's own documentation and files. Tell us if something is wrong or out of date.

### When another one suits you better

- **BlueMap** if you need another platform than Paper, an older Minecraft version, a night view, or the map in an SQL database.
- **squaremap** if a flat map is enough. It takes a little less work to draw, and less space.
- **dynmap** if you need an older Minecraft version or storage in S3.

## How it works

- One thread for all worlds looks at the loaded chunks in the server's memory, five times a second. So it finds every change, whoever made it: players, commands, water, fire or other plugins. It draws only what the change can be seen in, and open pages get only the difference. A new block shows up in less than a second.
- The same thread looks every 5 seconds which chunks the server has saved again. That finds what was built while the map was off.
- While drawing rests to keep to `core-percent`, all of that goes on. A change does not wait because of new land: new land waits longer instead.
- On a server that keeps its chunks in another way than Paper 26.3, the map uses Bukkit's events and copies of chunks instead. Changes by commands and by some plugins then take longer to show up.
- With `core-percent` above 100, other threads read the saved chunks of new land, and two or more build it at once: two with 200, three with 400. Their work counts towards the limit too. Each needs about 100 MB of memory while there is new land, so there is one for every 512 MB that the server may use. With 100 or less there are none.
- The main thread only looks up where players are, once a second and only while somebody has the map open.
- It stops drawing while a tick takes more than 45 ms.
- [Jetty](https://jetty.org) serves the page, inside the plugin. Files are packed already and browsers keep them for good, so a visit costs the server a few milliseconds.

## Limits

- Heights from -64 to 319.
- Up to 40,000 blocks from the middle to each side. Such worlds need memory for the view from afar: by our estimate about 340 MB for 66,000 x 33,000 blocks. We have not run one that large.
- Not drawn yet: banners, text on signs, night.

## Licence

PrettyMap is free software under the [GNU General Public License, version 3](LICENSE). You may use, change and share it. Whoever shares a changed version shares its code under the same licence.

## Libraries

The jar contains Jetty, Configurate, GeAnTyRef, option and plugin-infrastructure. Their licences are in `META-INF/licenses` inside it.
