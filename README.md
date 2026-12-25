# LiveMap

A 3D web map of a Minecraft world, for Paper. One jar, no database and no other program.

## Install

1. Put the jar into `plugins/` and start the server once.
2. Open `plugins/LiveMap/settings.yml`. Set the world, the middle and the radius, and set `accept-mojang-download` to `true`. The map needs Minecraft's textures. They belong to Mojang and are not in this plugin, so your server downloads its own copy.
3. Restart the server. The map is on port 8110 and fills up from the middle outwards.
4. Put your web server with https in front of it. Safari runs the map several times slower without https.

`resource-packs` takes your own packs, such as the one Nexo makes. Check that you may show their textures on a website.

## Commands

| Command | What it does | Permission |
| --- | --- | --- |
| `/livemap status` | Says how much is left to draw and how many pages are open | `livemap.admin` |
| `/livemap redraw` | Draws everything again; the old map stays on show | `livemap.admin` |
| `/livemap reload` | Reads the title and the drawing speed again; everything else needs a restart | `livemap.admin` |
| `/livemap hide` | Takes you off the map, also after a restart | `livemap.hide` |
| `/livemap show` | Brings you back | `livemap.hide` |

Operators have `livemap.admin`, everybody has `livemap.hide`.

## Players

Players in the world of the map are on it, with their name and face. Spectators, invisible players, players hidden by a vanish plugin and those who used `/livemap hide` are not. `show-players: false` leaves everybody out.

For the faces your server gets the skins of players on the map from `textures.minecraft.net`, once for each skin, and keeps the 8 x 8 dots of the face in `plugins/LiveMap/faces/`. The browsers of visitors only ever ask your server. `player-faces: false` turns this off.

## How it works

- A thread of its own looks every 5 seconds which chunks the server has saved again. It reads those from the world's files and redraws only places whose blocks are different. A new building therefore shows up a few seconds after the server saves its chunk, not when the block is placed.
- The main thread only looks up where players are, once a second and only while somebody has the map open.
- It stops drawing while a tick takes more than 45 ms.

## Limits

- Heights from -64 to 319, one world.
- Chunks saved with LZ4 cannot be read. Keep `region-file-compression` on `deflate`.
- Not drawn yet: custom furniture, banners, text on signs, night.
