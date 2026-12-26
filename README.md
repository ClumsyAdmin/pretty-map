# PrettyMap

A 3D web map of a Minecraft world, for Paper. One jar, no database and no other program.

## Install

1. Put the jar into `plugins/` and start the server once.
2. Open `plugins/PrettyMap/settings.yml`. Set the worlds with their middle and radius, and set `accept-mojang-download` to `true`. The map needs Minecraft's textures. They belong to Mojang and are not in this plugin, so your server downloads its own copy.
3. Restart the server. The map is on port 8110 and fills up from the middle outwards.
4. Put your web server with https in front of it. Safari runs the map several times slower without https.

`resource-packs` takes your own packs, such as the one Nexo makes. Check that you may show their textures on a website.

## Several worlds

`worlds` in `settings.yml` lists what is on the map. The page then has a switch between them, and opens with the first one. The Nether is drawn without its roof.

A file from before there was a list still works, and its map stays as it is. When you change to the list, put the world you already have first.

## Search

People can search for players, for the names of markers in all layers of the open world, also in those that are switched off, and for coordinates such as `120 -40`.

## Markers

Plugins can put points, lines and areas on the map, and `markers.yml` takes your own without a plugin. See [docs/markers.md](docs/markers.md).

## Add-ons for other plugins

Each is a small jar of its own that goes into `plugins/` next to PrettyMap. PrettyMap does not need them. They have no settings, and each layer has its switch under Layers on the page.

| Jar | Needs | Layers |
| --- | --- | --- |
| `prettymap-realty` | Realty, WorldGuard | Plots for sale and plots for rent, both off at first. They say the price, never whose the plot is. With `listing` in its `config.yml` each links to its page on your website |
| `prettymap-directions` | Directions, WorldGuard | Stations, bus stops, and train lines, which are off at first and go straight from station to station |

A plot's new price or tenant shows within about a second. Every hour all plots are read again.

## Commands

| Command | What it does | Permission |
| --- | --- | --- |
| `/prettymap status` | Says how much is left to draw and how many pages are open | `prettymap.admin` |
| `/prettymap redraw` | Draws everything again; the old map stays on show | `prettymap.admin` |
| `/prettymap reload` | Reads the title, the drawing speed, `markers.yml` and the icons again; everything else needs a restart | `prettymap.admin` |
| `/prettymap hide` | Takes you off the map, also after a restart | `prettymap.hide` |
| `/prettymap show` | Brings you back | `prettymap.hide` |

Operators have `prettymap.admin`, everybody has `prettymap.hide`.

## Players

Players are on the map of the world they are in, with their name and face. Spectators, invisible players, players hidden by a vanish plugin and those who used `/prettymap hide` are not. `show-players: false` leaves everybody out.

For the faces your server gets the skins of players on the map from `textures.minecraft.net`, once for each skin, and keeps the 8 x 8 dots of the face in `plugins/PrettyMap/faces/`. The browsers of visitors only ever ask your server. `player-faces: false` turns this off.

## How it works

- One thread for all worlds looks at the loaded chunks in the server's memory, five times a second. So it finds every change, whoever made it: players, commands, water, fire or other plugins. It draws only what the change can be seen in, and open pages get only the difference. A new block shows up in less than a second.
- The same thread looks every 5 seconds which chunks the server has saved again. That finds what was built while the map was off.
- On a server that keeps its chunks in another way than Paper 26.3, the map uses Bukkit's events and copies of chunks instead. Changes by commands and by some plugins then take longer to show up.
- The main thread only looks up where players are, once a second and only while somebody has the map open.
- It stops drawing while a tick takes more than 45 ms.

## Limits

- Heights from -64 to 319.
- Chunks saved with LZ4 cannot be read. Keep `region-file-compression` on `deflate`.
- Not drawn yet: custom furniture, banners, text on signs, night.
