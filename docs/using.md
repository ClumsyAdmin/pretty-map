# Using PrettyMap

## How the map opens

In `settings.yml` each world can have a `start`: the place in the middle, how many blocks the window shows, and whether the view is flat, angled or 3D, which looks along the streets. Without it the whole world is shown from above, or what is there of a new one. `icon-names` says whether the names of icons always show, or only under the mouse, and `icon-names-side` on which side of the icon.

## Links to a place

The address in the browser follows the map: `?at=2989,2893,350,48,30` is x, z, the distance of the camera, how far it is tilted and which way it is turned. For a world other than the first, its name comes before that: `?at=world_nether/120,-40,350`. Copy the address to show somebody the place. Older links with a `#` still work.

Discord and other chats show a picture of the place from above below such a link. The plugin draws it when a chat asks for it, from the files of the map, and never saves it: it stays in memory for a minute. The game comes first: a thread that gives way to all others draws at most 20 a minute, one at a time, and none while a tick takes more than 45 ms. A chat then shows the link without a picture. Links with a `#` only show the whole map, as servers do not hear what comes after it.

For the pictures, set `link` in `settings.yml` to the address of the map, which chats have to be able to open without logging in. With `link-previews: false` there are none.

## As an app

People can install the map as an app, with its own icon and window: on an iPhone with Share and "Add to Home Screen", in Chrome and Edge with "Install". Chrome and Edge offer that only over [https](https.md). The map still needs a connection.

The app has the name in `title`. For your own icon, put a square PNG file, best 512 pixels wide, into `plugins/PrettyMap/app-icon.png` and run `/prettymap reload`. Use one without transparent parts, as an iPhone makes them black.

## Several worlds

`worlds` in `settings.yml` lists what is on the map. The page then has a switch between them, and opens with the first one. The Nether is drawn without its roof.

A file from before there was a list still works, and its map stays as it is. When you change to the list, put the world you already have first.

## Search

People can search for players, for the names of markers in all layers of the open world, also in those that are switched off, and for coordinates such as `120 -40`.

The map shows the coordinates under the mouse, and on a phone those in the middle of the map. A click there copies them, as `2814 ~ 4152`, which can be pasted into commands such as `/tp`. With `copy-coordinates-as: '{x} {z}'` in `settings.yml` it is the numbers alone. A right-click on the map offers the coordinates of that place, and a click on a player or a marker shows theirs.

## Players

With the module players, players are on the map of the world they are in. Near the camera they are little people with their own skin, who walk through the streets and disappear behind houses and trees. Who flies leans forward, who glides lies in the air with wings, and who rides sits; what they ride is not drawn. Farther away, from straight above, and where something stands before them, each is a face on a pin. Close up everybody has their name, and otherwise it shows under the mouse. Where many stand in one spot, not all pins have room: come closer, or use the list. Spectators, invisible players, players hidden by a vanish plugin and those who used `/prettymap hide` are not. Without the module nobody is on it.

People can switch the players off for themselves under Layers. A player they follow stays on the map.

For this your server gets the skins of players on the map from `textures.minecraft.net`, once for each skin, and keeps them in `plugins/PrettyMap/modules/players/faces/`. The browsers of visitors only ever ask your server. With `faces: false` in the module's `config.yml` all look the same: plain grey people and white pins.

## Commands

| Command | What it does | Permission |
| --- | --- | --- |
| `/prettymap` | Gives a link to the map | Everybody |
| `/prettymap status` | Says how much is left to draw and how many pages are open | `prettymap.admin` |
| `/prettymap redraw` | Draws everything again; the old map stays on show | `prettymap.admin` |
| `/prettymap reload` | Reads the title, the link, the drawing speed, the address, port and certificate, `markers.yml`, the icons, also that of the app, and the settings of modules again; worlds, packs and aliases need a restart | `prettymap.admin` |
| `/prettymap hide` | Takes you off the map, also after a restart. Needs the module players | `prettymap.hide` |
| `/prettymap show` | Shows you on the map, also when you fly, glide or ride. This is how everybody begins. Needs the module players | `prettymap.hide` |
| `/prettymap show pin` | Shows you only as a pin with your face and name, not your height, which way you look or whether you fly, glide or ride. Needs the module players | `prettymap.hide` |

`/map` does the same as `/prettymap`. `aliases` in `settings.yml` changes that name or adds more.

Operators have `prettymap.admin`, everybody has `prettymap.hide`.

## Your own resource packs

`resource-packs` takes your own packs. For Nexo, take the [module](modules.md) `prettymap-nexo`, which follows its pack by itself. Check that you may show their textures on a website.
