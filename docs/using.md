# Using PrettyMap

## How the map opens

In `settings.yml` each world can have a `start`: the place in the middle, how many blocks the window shows, and whether the view is flat, angled or 3D, which looks along the streets. Without it the whole world is shown from above, or what is there of a new one. `icon-names` says whether the names of icons always show, or only under the mouse, and `icon-names-side` on which side of the icon.

## Several worlds

`worlds` in `settings.yml` lists what is on the map. The page then has a switch between them, and opens with the first one. The Nether is drawn without its roof.

A file from before there was a list still works, and its map stays as it is. When you change to the list, put the world you already have first.

## Search

People can search for players, for the names of markers in all layers of the open world, also in those that are switched off, and for coordinates such as `120 -40`.

The map shows the coordinates under the mouse, and on a phone those in the middle of the map. A click there copies them. A right-click on the map offers the coordinates of that place, and a click on a player or a marker shows theirs.

## Players

With the module players, players are on the map of the world they are in, with their name and face. Spectators, invisible players, players hidden by a vanish plugin and those who used `/prettymap hide` are not. Without the module nobody is on it.

People can switch the players off for themselves under Layers. A player they follow stays on the map.

For the faces your server gets the skins of players on the map from `textures.minecraft.net`, once for each skin, and keeps the 8 x 8 dots of the face in `plugins/PrettyMap/modules/players/faces/`. The browsers of visitors only ever ask your server. `faces: false` in the module's `config.yml` turns this off.

## Finding the map

Once the map has a link, `/map` gives it to everybody. It also stands in the game's pause menu, for players who join from then on.

A link in a chat such as Discord shows the `title` of `settings.yml`. Put a picture named `preview.png` into `plugins/PrettyMap/`, and it shows that as well. The browser's tab has the `server-icon.png` of your server.

## Commands

| Command | What it does | Permission |
| --- | --- | --- |
| `/prettymap` | Gives a link to the map | Everybody |
| `/prettymap here` | Gives a link to the place where you stand. Only you see it | Everybody |
| `/prettymap accept` | Agrees to the download of Minecraft's textures and starts the map; tries again when that went wrong | `prettymap.admin` |
| `/prettymap link <address>` | Says where players can open the map | `prettymap.admin` |
| `/prettymap status` | Says how much is left to draw, how many pages are open, and whether somebody from outside could open the map | `prettymap.admin` |
| `/prettymap redraw` | Draws everything again; the old map stays on show | `prettymap.admin` |
| `/prettymap reload` | Reads the title, the link, the drawing speed, the address, port and certificate, `markers.yml`, the icons and the settings of modules again; worlds, packs and aliases need a restart | `prettymap.admin` |
| `/prettymap hide` | Takes you off the map, also after a restart. Needs the module players | `prettymap.hide` |
| `/prettymap show` | Brings you back. Needs the module players | `prettymap.hide` |

`/map` does the same as `/prettymap`. `aliases` in `settings.yml` changes that name or adds more.

What you choose with `accept` and `link` is kept in `plugins/PrettyMap/by-command.properties`. `settings.yml` is never changed, and a link in there counts more.

Operators have `prettymap.admin`; without operators, give it with your permissions plugin, such as `/lp group admin permission set prettymap.admin true` in LuckPerms. The console may use every command except `here`, `hide` and `show`.

Everybody has `prettymap.hide`.

## Your own resource packs

`resource-packs` takes your own packs. For Nexo, take the [module](modules.md) `prettymap-nexo`, which follows its pack by itself. Check that you may show their textures on a website.
