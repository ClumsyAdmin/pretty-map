# Using PrettyMap

## How the map opens

In `settings.yml` each world can have a `start`: the place in the middle, how many blocks the window shows, and whether the view is flat, angled or 3D, which looks along the streets. Without it the whole world is shown from above, or what is there of a new one. `icon-names` says whether the names of icons always show, or only under the mouse, and `icon-names-side` on which side of the icon.

## As an app

People can install the map as an app, with its own icon and window: on an iPhone with Share and "Add to Home Screen", in Chrome and Edge with "Install". Chrome and Edge offer that only over [https](https.md). The map still needs a connection.

The app has the name in `title`. For your own icon, put a square PNG file, best 512 pixels wide, into `plugins/PrettyMap/app-icon.png` and run `/prettymap reload`. Use one without transparent parts, as an iPhone makes them black.

## Several worlds

`worlds` in `settings.yml` lists what is on the map. The page then has a switch between them, and opens with the first one. The Nether is drawn without its roof.

A file from before there was a list still works, and its map stays as it is. When you change to the list, put the world you already have first.

## Search

People can search for players, for the names of markers in all layers of the open world, also in those that are switched off, and for coordinates such as `120 -40`.

The map shows the coordinates under the mouse and how high the ground is there, and on a phone those in the middle of the map. A click there copies x and z, as `2814 ~ 4152`, which can be pasted into commands such as `/tp`. With `copy-coordinates-as: '{x} {z}'` in `settings.yml` it is the numbers alone. A right-click on the map offers the coordinates of that place, and a click on a player or a marker shows theirs.

## Measuring

The ruler beside the coordinates starts it. Each click or tap on the map adds a point, and a click on the first point closes the line. The panel shows how long the line is, the height difference between its ends or the area it goes around, the steepest slope, and how high the ground is along it. With the keyboard, move the map and press Enter for a point in the middle. Escape ends it; the points are still there when it is opened again, until Clear or another world.

Heights are not exact: the map knows one for each 8 x 8 blocks, in steps of 2 blocks. In a test on one world the height was within 5 blocks for 9 of 10 places with grass or a road, but on steep rock it was often 10 blocks off, and sometimes 30. Slopes are measured over 16 blocks. A line longer than 16,000 blocks shows no slope and no heights along the way.

## Heights and the sea

Three layers at the end of the list show how high things are. They are off until somebody switches them on.

- **Height colours** go from violet for low land over green to yellow for what is high. The sea keeps its own colour.
- **Contour lines** run at every 5 blocks of height, also around buildings, and at every 10, 20 or more the farther away you are.
- **Sea level** has a slider that raises the sea by up to 100 blocks and shows what would be under water: the deeper, the darker. It says which land lies lower than that, also behind a dam, and not how water would flow there.

Close up heights are exact to the block. From far away the map is drawn in cells of several blocks, which count as high as their top. The Nether and the End have no sea to raise.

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
| `/prettymap reload` | Reads the title, the link, whether websites may use the [API](api.md), the drawing speed, the address, port and certificate, `markers.yml`, the icons, also that of the app, and the settings of modules again; worlds, packs and aliases need a restart | `prettymap.admin` |
| `/prettymap hide` | Takes you off the map, also after a restart. Needs the module players | `prettymap.hide` |
| `/prettymap show` | Shows you on the map, also when you fly, glide or ride. This is how everybody begins. Needs the module players | `prettymap.hide` |
| `/prettymap show pin` | Shows you only as a pin with your face and name, not your height, which way you look or whether you fly, glide or ride. Needs the module players | `prettymap.hide` |

`/map` does the same as `/prettymap`. `aliases` in `settings.yml` changes that name or adds more.

Operators have `prettymap.admin`, everybody has `prettymap.hide`.

## Your own resource packs

`resource-packs` takes your own packs. For Nexo, take the [module](modules.md) `prettymap-nexo`, which follows its pack by itself. Check that you may show their textures on a website.
