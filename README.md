# LiveMap

A 3D web map of a Minecraft world, for Paper. One jar, no database and no other program.

## Install

1. Put the jar into `plugins/` and start the server once.
2. Open `plugins/LiveMap/settings.yml`. Set the world, the middle and the radius, and set `accept-mojang-download` to `true`. The map needs Minecraft's textures. They belong to Mojang and are not in this plugin, so your server downloads its own copy.
3. Restart the server. The map is on port 8110 and fills up from the middle outwards.
4. Put your web server with https in front of it. Safari runs the map several times slower without https.

`resource-packs` takes your own packs, such as the one Nexo makes. Check that you may show their textures on a website.

## Commands

All need the permission `livemap.admin`, which operators have.

| Command | What it does |
| --- | --- |
| `/livemap status` | Says how much is left to draw and how many pages are open |
| `/livemap redraw` | Draws everything again; the old map stays on show |
| `/livemap reload` | Reads the title and the drawing speed again; everything else needs a restart |

## How it works

- A thread of its own looks every 5 seconds which chunks the server has saved again. It reads those from the world's files and redraws only places whose blocks are different. A new building therefore shows up a few seconds after the server saves its chunk, not when the block is placed.
- The main thread only looks up where players are, once a second and only while somebody has the map open.
- It stops drawing while a tick takes more than 45 ms.

## Limits

- Heights from -64 to 319, one world.
- Chunks saved with LZ4 cannot be read. Keep `region-file-compression` on `deflate`.
- Not drawn yet: custom furniture, banners, text on signs, night.
