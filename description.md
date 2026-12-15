# M0-Dev Tools

M0-Dev Tools is a client-side toolbox for Minecraft modders, builders, and technical players, on Fabric and NeoForge. It bundles overlays, HUDs, movement helpers, macros, scripting, automation, and debugging tools into one mod.

**Version 2.7.0-RC (release candidate) for Minecraft 26.3 (Java 25). Needs either Fabric Loader and Fabric API, or NeoForge.**

**Some modules (X-Ray, Freecam, Reach, Instant Break, Entity Radar, schematic Easy Place and Printer, creative no-clip) only work when the server also has the mod installed and opts in.**

## Installation

1. Download the jar for your loader (`M0-DevTools-fabric-…` or `M0-DevTools-neoforge-…`).
2. Fabric also needs Fabric API. No config library is needed.
3. Optional: for Kotlin (`.kts`) scripts, add the separate Kotlin add-on for your loader (about 62 MB).
4. Put the jars in your `mods` folder and launch.

It works client-only on any server. With the mod also on a server (it is never required from players), the opt-in features above unlock. Portable-block commands (`/craft`, `/ec`, `/anvil`, `/trash`, ...), `/mobai`, `/mobdrops` and saving item data are open to everyone; WorldEdit and block data requests need operator rights. `/m0info` prints a copyable report for bug reports.

Everything you create lives in `config/m0-dev-tools` (scripts, images, script data, automation logs) plus `m0-dev-tools-variables.json` and `m0-dev-tools-recordings`.

## Disclaimer

This started as a personal project and I decided to release it publicly. It may contain bugs and unfinished features, and some features may not work with certain servers or other mods. Use at your own risk.

Things can change with any update, and I may not be able to provide support for every issue.

# Updates

See version changelog for the full list.

## What's new in 2.7.0-RC

- **Datapack editor** (`/packide`): a separate window for datapacks and resource packs, with commands checked by the game, forms checked by its codecs, model, pixel and NBT editors, a dialog designer with a map, glyph fonts, Selector X-ray (`/selectorxray`), and editing on servers that have the mod.
- **World map 3D view** rebuilt on the game's own renderer, with a generation timeline.
- **Client layout** (experimental, off by default): the game view shrinks to leave margins, with left and right docks of live pages that you can resize by dragging.
- **Flat menus**: sharp-edged buttons, fields, cards, switches and tabs across the mod's screens.
- Placeholder suggestions in commands no longer cover the game's own list.

## What's new in 2.6.0-RC

- **Packet inspector** moved into the Canvas sidebar as a Packets tab, with field lists, field filters, login/configuration packets, resend and edit, drop and break rules, and saved captures.
- **Registries tab** in the workbench for browsing every registry and tag, with copyable commands.
- **Script folders and modules**: folders and pinning in the Scripts tab, `m0.load` / `m0.run` with arguments, `import`/`export` in JavaScript, and a Chat tab. Renaming a script keeps keybinds and rules pointing at it.
- **Schematic printer settings**: round delay, retry time, reach cap, placement order and up to 8 blocks per tick.

## What's new in 2.5.0-BETA

- **Automation editor, rebuilt**: one page that reads like a sentence (WHEN, ONLY IF, AND, THEN), with the settings first, searchable dropdowns instead of cycling buttons, Tab suggestions for fields, blocks, items, macros, scripts, modules and placeholders, and a live **regex tester**.
- **Condition groups**: nest ALL / ANY / NONE groups for any `(a AND b) OR c` logic, on event filters, conditions and on single actions ("only run if").
- **New triggers and actions**: an **At time** event with a cron-style schedule, and a **Wait ticks** action. Tick and move rules now really run every tick.
- **Dry run** explains how a rule treats an event without running it; Test fire, Copy and ready-made Templates are in the editor.
- **User variables** (`{var.name}`, `/var`, a Set variable action, `m0.vars`) saved between sessions, plus **placeholder functions** (`{round(player.x,1)}`, `{calc(...)}`, `{if(...)}`) and your own **custom placeholders**.
- **Scripting API**: event hooks and timers (`m0.on`, `m0.every`, `m0.after`), module control, inventory and world helpers, small file storage, HTTP for async scripts, clipboard, and an error history with line numbers (`/runscript errors`).
- **Script editor** gets a Placeholders tab with live values, full API docs, many more snippets and nine new starter scripts.
- **More automation**: triggers for items gained or lost, entities nearby, key presses and variable changes; actions to play a sound, show a title, run another rule, post to a **Discord webhook** and log to a file; a per-rule **run history** and drag-to-reorder.
- **Update checker** tells you in chat when Modrinth has a newer release.
- **Canvas images** load from `config/m0-dev-tools/images` as PNG, JPG or animated GIF.
- A slimmer workbench sidebar, script editor typing and rename fixes, and `runDebugMap` for one or both loaders.

## What's new in 2.4.0-BETA

- **Autopilot** tab with bundled **Baritone** (walk to coordinates, mine, follow, farm, explore) and an **action recorder** that records and replays movement, looking, inventory and chest clicks, can walk back to where it started, and recovers when a replay drifts off its path.
- **Profiler** tab in the Canvas sidebar: see which entity types, block entities and chunks take the tick, live, on the server or the client.
- **Cave Finder** outlines the caves around you through the walls.
- **Fast Join** skips the "Loading terrain" screen and holds you in place until the ground is ready; **Fast Quit** leaves a world at once while it saves in the background.
- **HUD canvas** gets gauge, graph, crosshair, group, image and compass elements, many more shapes, condition rules, style templates and new entity placeholders. The Canvas is now the one place for HUD elements, with a collapsible, scrolling sidebar.
- **Workbench**: a rebuilt Keyboard tab with a floating macro editor, a command builder with wait and if steps, new Waypoints (with categories) and X-Ray tabs, and placeholders you can type in chat.
- **Schematics** count container contents, break down raw materials and what is missing, verify the build against the world, and can be edited (palette swap, tilt, layer paste, undo).
- **WorldEdit expansion**: weighted patterns and masks, many new commands, brushes, symmetry and an Axiom-style gizmo.
- **Loot viewer** rolls any loot table and shows its chances; the world map shows the world border; **chunk pregeneration** and a **world downloader**.

## What's new in 2.3.0-BETA

- **Schematics**: load `.litematic` and `.schem` files, adjust them in the world, and build them with paste, easy place or the printer.
- **WorldEdit clipboard** with a ghost preview, creative no-clip, more Tweaks and server placeholders.
- **Pickup feed** rebuilt with new styles, and the map zooms out much further.
- **WorldEdit selection types** with size labels and colour themes, a new Debug Draw editor, spawner ranges and cleaner chat.
- **MidnightLib is no longer needed.**

## What's new in 2.2.0-BETA

- **NeoForge support**, alongside Fabric.
- **`/m0info`**: a copyable report of versions, script engines and server-side features.
- **Smaller download**: Kotlin scripting moved to a separate add-on, and JavaScript now runs on Rhino (see the changelog before updating scripts).
- **Fixes**: JavaScript and Kotlin scripting in the released jar, JavaScript `server.execute` callbacks, getting kicked in freecam, a command block settings crash.

## Default keybindings

All keys can be changed in Options → Controls → Key Binds (category "M0-Dev Tools"). Mod hotkeys are ignored while F3 is held, so vanilla F3 debug shortcuts never trigger them.

| Action                         | Default key             |
|--------------------------------|-------------------------|
| Open ClickHUD                  | `` ` `` (grave / tilde) |
| Open Module Browser            | `N`                     |
| Open Macro Manager / Workbench | `M`                     |
| Open Macro Workbench (Canvas)  | `K`                     |
| Open Script Editor             | `,` (comma)             |
| Toggle Client Layout           | `\` (backslash)         |
| Open Command History           | `;` (semicolon)         |
| Open Message History           | `'` (apostrophe)        |
| Toggle Secondary Chat          | `Y`                     |
| Open Entity Radar Screen       | `R`                     |
| Toggle Freecam                 | `U`                     |
| Zoom (hold)                    | `Z`                     |
| Freelook (hold)                | Left Alt                |
| Toggle Fullbright              | `J`                     |
| Toggle Xray                    | `]`                     |
| Open Xray Menu                 | `[`                     |
| Toggle Block Inspector         | `F10`                   |
| Open World Map                 | `H`                     |
| Minimap Zoom In / Out          | `=` / `-`               |
| Toggle Watson CoreProtect      | `.` (period)            |

Unbound by default (bind them if you use them): Redstone / Light / Slime Chunk / Biome Border / Command Block overlay toggles, Redstone BUD order, waypoint add/list/GUI/render toggle, Toggle Minimap, quick teleport up/down/forward/left/right, Freecam control player / save spot / next spot, Ruler mark point, Packet Inspector, Tick freeze / step / slower, Chest finder search, cycle placement restriction, next module profile, Macro Workbench (Keyboard tab), and Better Command Block UI area selection.

## Feature overview

### Module menus, favourites and profiles

- **ClickHUD** (`` ` ``) - keyboard menu drawn over the game, so you can keep moving while it is open
  - Categories, modules and settings in three columns, with on/total counts per category
  - Arrows to move (hold to repeat), PgUp/PgDn/Home/End to jump, Right for settings, Enter to toggle or apply
  - Long lists scroll; each category remembers where you were
  - Right Shift stars a module; favourites get their own category
- **Module Browser** (`N`) - search every module by name, id or category, toggle with a click, and change settings with the mouse (number settings are sliders you can drag, scroll or type into). Opened from ClickHUD it starts on the highlighted module
- **Saved state** - module on/off states and settings are remembered between launches and restored when you join a world. Modules that need server opt-in are never switched on automatically
- **Profiles** - `/m0profile save|load|list <name>`, `/m0profile next` (also a keybind)

### Visual overlays & inspectors

- **Light level overlay** - light levels on blocks, with a "Spawn spots" mode (red = mobs can spawn any time, yellow = only at night)
- **Redstone power overlay** - wire power, repeater delay (and lock), comparator output and mode, torch and powered states. Component labels float above the block and face you, so they stay readable
- **Redstone update order / BUD overlay** - shows the order of redstone dust updates
- **Redstone Timeline** - logic-analyser for your contraptions (see [Redstone Timeline](#redstone-timeline))
- **Slime chunk overlay** - highlights slime chunks (singleplayer, needs the seed)
- **Biome border overlay** - biome boundaries
- **Chunk border overlay** - chunk borders, plus region file borders and which `r.X.Z.mca` you're in
- **Structure bounding boxes** - outlines villages, monuments, mineshafts, strongholds and more, with their pieces and name labels (singleplayer only: servers don't send structure data)
- **Range overlays** - beacon and conduit reach, spawn chunks (`/ranges spawnradius <n>`), the 128-block random-tick ring and the 24/32/128 mob spawn/despawn spheres. `/ranges pin` keeps the rings at your AFK spot
- **Debug views** - collision shapes vs. walk-through outlines, heightmaps, block entities with counts per type and the busiest chunk, fluid levels with flow arrows (`/debugview <collision|heightmaps|blockentities|fluids> [on|off]`)
- **Portal linker** - remembers nether portals you use, shows where the portal you stand in leads, and warns when the way back ends at a different portal (`/portal`, `/portal forget`)
- **Command block overlay** - command block contents in the world
- **Block inspector / WAILA-style block text** - details of the block you look at
- **NBT info HUD**, **NBT tooltips**, **shulker preview tooltips**
- **Entity radar / entity list** and **entity health bars**
- **Item pickup notifier**
- **Mob drops tracker** (`/mobdrops`) - kills, items per minute, unique items
- **Mob AI visualizer** (`/mobai`) - active goals, targets and paths

### Client layout (experimental)

- Shrinks the 3D game view to leave margins (Settings → "Client Layout Enabled", or `\`). The left and right margins are
  docks with an icon strip and live pages: modules, nearby entities, command and message history, waypoints (click again
  to stop tracking), the Info page and pages you build yourself.
- Each page can live in the left dock, the right dock or be turned off (Layout page). In chat, drag a dock or margin edge
  to resize it; Shift snaps to 5 px, and holding Ctrl shows the handle.

### Datapack editor & Selector X-ray

- `/packide` opens a datapack editor in its own window (singleplayer or LAN host, not macOS): templates, completion and
  error checking from the game's parser, save and reload with a problem list, and a score/storage watch.
- `/selectorxray <selector>` shows what a selector matches in the world, and why other entities are rejected.

### Building, movement & utility tools

- **Xray** - selected blocks through walls (server opt-in)
- **Instant break**, **fast block placement**, **reach** (server opt-in where needed)
- **Placement restriction** - while holding right-click, blocks only go on the `plane`, `face`, `column` or `line` set by the first block (`/placement <mode|off>` or a keybind)
- **Ruler** - mark two blocks to see size, block count, area and distance (`/ruler mark` or a keybind)
- **Farm rate meter** - `/farmrate start [radius|selection]` counts items appearing in a zone, `/farmrate inventory` counts what you pick up; totals, items per hour, last 5 minutes, `/farmrate copy` for CSV
- **Inventory move**, **Mouse Tweaks**-style controls, **bridging tweaks** (snapping, torch placement, slab assist, replaceable targets)
- **Fullbright**, **held light** (dynamic light from held torches, lanterns, ...), **zoom**
- **Freelook** - hold Left Alt to orbit the camera around your player while it keeps looking and walking the same way (hold or toggle)
- **Chest finder** - remembers what's in every container you open (per world and dimension, shulker box contents included). `/finditem <item>` tells you where it is and highlights the containers through walls with an arrow to the nearest; `/finditem gui` or a keybind opens a searchable grid of everything you've stored
- **Tick controls** - keys for vanilla `/tick freeze`, `/tick step` and slower tick rates, with a HUD badge while frozen (needs `/tick` permission)
- **Autopilot** tab - bundled **Baritone** (walk to coordinates or a waypoint, mine, follow, farm, explore, with Break/Place/Sprint/Parkour switches) and an **action recorder** that records movement, looking, inventory and chest clicks, then replays once or in a loop, walks back to the start first and corrects drift
- **Cave Finder** - outlines caves around you through walls (server opt-in, like X-Ray)
- **Fast Join** / **Fast Quit** - skip the "Loading terrain" screen (you are held until the ground is ready), and leave a world at once while it saves in the background
- **Chunk pregeneration** (singleplayer / LAN host) - `/pregen start <radius> [x z]`, `pause|resume|cancel|status`
- **World downloader** - `/worlddl start [name]` saves every chunk a multiplayer server sends into a new local world; `stop`, `save`, `status`
- **Freecam** - move the camera away from your body
  - Your player stays visible ("Show Player Model")
  - "Control player" moves your player while the camera stays put
  - Saved camera spots per world (`/freecam save [1-9]`, `/freecam go <1-9>`, `/freecam list`) and `/freecam speed <x>`
  - Optionally turns off when you take damage
- **Camera paths** - `/camera` keyframes and playback; `/camera record [seconds]` turns a flight into a path
- **Minimap** - six shapes, rotating or north-up, with zoom, dots or mob heads, waypoints, cave mode, chunk grid, slime chunks and info lines; move and resize it on the HUD canvas (off by default)
- **World map** (`H`) - saves what you explore per world, dimension and surface/cave layer; map-colour or textured view (real block textures, updating live), seed-viewer overlays (structures, slime chunks, biomes; exact in singleplayer, estimated on servers from an entered seed), mobs and spawn ranges, right-click for waypoints and teleport, waypoint search sorted by distance, death waypoints, PNG export. Mobs on the maps and cave mode need server opt-in on multiplayer
- **Waypoints** - beams, `/waypoint track <id|nearest|off>` HUD arrow, overworld waypoints shown in the nether (÷8) and back, saved per server or world
- **Quick teleport** - keybinds to hop up/down/forward/sideways; `/top`, `/up`, `/asc`, `/desc`, `/thru`, `/jumpto`
- **Hunger tweaks**, **HUD tweaks**, **Dynamic FPS** (lower frame rate when the window isn't focused)
- **Schematics** - save selections as `.litematic` files, load them (also ones made with Litematica), preview them as ghost blocks with mistakes outlined, view layer by layer, list materials and paste with undo (pasting needs the mod on the server and operator rights); `.schem` files too; easy place and printer (server opt-in on multiplayer); `//litematic` or the workbench tab
- **Profiler** - live overlay and per-entity lag attribution: entity types, block entity types, chunks and single entities ranked by time per tick, on the server (mod on the server, operator rights; singleplayer has both) or the client; `/m0profiler`, `/profiler start|stop|report`, export as text
- **Schematic tools** - material list with container and entity contents, raw-material breakdown, missing-materials tracker and editable rows; verifier with progress, per-layer and per-block errors; palette replace, block equivalence, vertical (X/Z) rotation, layer-limited paste, undo/redo for edits and pastes; `//litematic tools`
- **Loot Viewer** - loot tables of blocks, chests and mobs with every chance, and a roll simulator that uses the real table with your luck and held item; `/m0loot`
- **WorldEdit helpers** - client selection commands (`//pos1`, `//set`, `//replace`, `//stack`, ...), a clipboard with ghost preview (`//copy`, `//paste`, `//rotate`, `//flip`), and `//materials` counts every block type in the selection (with stacks and shulkers; `//materials copy` for CSV)

### Chat & workflow helpers

- **Secondary chat** - addon or replacement render modes, draggable multi-window chat, tabs with per-tab regex routing, unread indicators, timestamps, compact repeated messages, message selection and copying
- **Chat highlights** - `/highlight add <color> <word>` or `/highlight addregex <color> <regex>` colours matching text, `/highlight sound <n>` adds a ping; `{me}` matches your name
- **Command history** - browse and rerun earlier commands; in chat press **Ctrl+R** to fuzzy-search them (Ctrl+R again for older, Ctrl+Shift+R for newer)
- **Message history** and longer chat history
- **Portable-block commands** - `/craft`, `/ec`, `/anvil`, `/trash` and similar (need the mod on the server)
- **Update checker** - tells you in chat when Modrinth has a newer release for your loader and version
- **[Better Command Block UI](https://github.com/Tectato/BetterCommandBlockUI)** - improved command block editor
- **Registries tab** - browse every registry and tag the client knows, including datapack and mod entries, with the tags each entry is in and copyable `/give`, `/setblock` and `/summon` commands
- **UI utilities** - send/delay packets, save/restore GUI state, de-sync screens, close windows without packets, copy GUI title JSON, in-GUI command input
- **Packet inspector** - `/packets` browses sent and received packets with filters, sizes and in/out bandwidth graphs; `/packets top` for counts, `/packets stats` for bandwidth, `/packets pin <name>` graphs one type per second, `/packets export` saves a log. Packets show as field lists you can filter (`slot:4`, `phase:config`), resend and edit; `/packets rule` drops packets or stops recording at one; `/packets save` and `/packets load` keep a capture for later

### Redstone Timeline

- `/rstimeline start [radius]` (or "Record here") records every redstone component around you, tick by tick
- `/rstimeline` opens a logic-analyser view
  - One row per component, game ticks left to right
  - Hover for signal strength and pulse length
  - Click to set a mark that snaps to signal edges; the span to the cursor is measured in game and redstone ticks
  - Drag or arrows to pan, Ctrl+scroll or +/- to zoom
- **Copy** puts the whole recording on the clipboard as CSV
- The recorded area and the watched components are outlined in the world while recording
- **Freeze / Step / Freeze on change** buttons drive vanilla `/tick`: arm "Freeze on change" and the game freezes on the next signal change, then step through it tick by tick
- Add a **Redstone Timeline** element to the HUD canvas to watch the busiest components live while you play
- It reads what the client sees, so 0-tick pulses don't show

### Macros, HUD canvas, scripting & automation

- **Macro manager / workbench** (`M`) - macros with key bindings, a keyboard layout view, a Scripts tab and automation rules
- **HUD canvas** (`K`) - build your own HUD from buttons, text, macro lists, icons, bars, values, lists, inventory views, shapes, state badges, the redstone timeline and status widgets (armor/held durability, effect timers, low-durability alert), plus vanilla HUD elements you can move and scale. Each element has a settings panel with live preview. Supports layers, anchors, presets
- **Canvas images** - PNG, JPG or animated GIF from `config/m0-dev-tools/images`
- **Placeholders** - dynamic values (`{player.x}`, compass arrows, target info, ...) with provider extension points
- **Variables and placeholder functions** - named values saved between sessions (`{var.name}`, `/var set|add|toggle|remove|list|clear`, `m0.vars`), functions like `{round(player.x,1)}`, `{calc(hp/max_hp*100)}`, `{if(hp<10,LOW,ok)}`, item component placeholders (`{hand.enchants}`, `{armor.helmet.rarity}`), and your own with `/var define <name> <template>`
- **Scripts** in Groovy (`.groovy`), JavaScript (`.js`) and, with the Kotlin add-on, Kotlin (`.kts`)
  - Run with `/runscript <file>`, a keybind, a HUD button or an automation rule
  - Scripts run on the game thread with a 5 s limit; `// @async on` runs one in the background (2 min limit). `/runscript stop` and `/runscript running`
  - Every script gets an `m0` helper: `print`, `message`, `actionbar`, `chat`, `command`, `placeholders`, `macro`, `sleep`, `sync`, `checkCancelled`, plus event hooks and timers (`m0.on`, `m0.every`, `m0.after`), `m0.modules`, `m0.inventory`, `m0.blockAt`, `m0.nearbyEntities`, `m0.vars`, `m0.fs` (small files), `m0.http` (async scripts) and clipboard access
  - `/runscript errors` shows recent failures with line numbers; `/runscript hooks` lists running hooks
- **Script editor** (`,`) - a small IDE
  - Tabs, find/replace, go to line or symbol, comment, duplicate and move lines
  - Auto-closing brackets, syntax highlighting with problem markers
  - Snippets (Ctrl+J), formatting (Ctrl+Shift+F), a console tab, F5 run / Shift+F5 stop
  - Ctrl+E recent files; completions for `m0` and game objects with parameter names
- **Automation engine** (`/automation`)
  - Event triggers (chat, death, health, weather, level, world join/leave, a cron-style **At time** schedule, ...), nested AND / OR / NOT condition groups, and actions (commands, scripts, macros, module toggles, show-message, wait ticks), each with an optional "only run if"
  - A visual editor with dropdowns, Tab suggestions, a regex tester, a dry run and a run history
  - Triggers for items, entities, keys and variable changes; actions for variables, sounds, titles, other rules, webhooks and log files
  - Webhook action posts to Discord or any https JSON endpoint; per-rule cooldown, debounce and rate limit
  - Regex with capture groups (`{event.group1}`)
  - `/automation test` explains whether a rule would fire; `/automation template` lists ready-made rules
  - Folders, and export/import via the clipboard
- **Action runner** (`/actionrunner`) - queued use/attack/sneak/jump/drop/swap/slot actions and commands with delays

### Debugging & admin tools

- **`/draw`** - lines, boxes, circles, cylinders, spheres and selection outlines, saved and managed in a UI
- **`/getdata`** - block and entity NBT inspector and editor with a data browser. **Quick Edit** (`/getdata quick`) changes an entity's name, health and flags or a block's state properties, and shows the exact `/data` / `/setblock` commands first. The SNBT editor has undo/redo, formatting, bracket matching, line numbers and error locations
- **`/itemdata`** - item component inspector and editor with metadata, type hints and templates; Save shows what changed before sending, with undo
- **Watson / CoreProtect tracker** (`/watson`) - Watson-style visualisation of CoreProtect lookups with tracers, vectors, TTL, search and teleport helpers
- **Block scanner** (`/scanblocks <radius> [block]`) - counts blocks; with a block it outlines every match and points to the nearest
- **Math** (`/math`) - expressions, variables (`x = 5*64`, `ans`, `px py pz`) and Minecraft units: `/math 3000 in stacks`, `/math 1200 ticks in s`, `/math px in nether`
- **`/glow <type|hostile|passive|items|players|all> [color]`** - client-side glowing outlines on entities
- **Command completion** for SNBT in `/summon` and `/data` (keys and values), NBT paths, and item component values
- Placeholder tester (`/parseplaceholder`)

### Tweaks module

- **Particles**: hide own effect particles, disable block-breaking particles, hide all particles
- **Rendering**: hide offhand item, hide entities, block entities, beacon beams, dead mobs, armor stands and falling blocks
- **Overlays**: hide fire, underwater and freeze overlays and nausea effects
- **Environment**: disable nether fog, rain effects and render-distance fog
- **Portals**: keep screens open in portals, mute the portal sound
- **Audio**: disable sounds
- **Movement**: disable wall-unsprint, angel block placement, permanent sneak and sprint, creative no-clip (server opt-in)
- **Camera**: disable hurt shake and view bobbing

## Scripting examples

Open the script editor with `,` (default).

#### Groovy: give yourself a starter kit (singleplayer)
```groovy
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

player.addItem(new ItemStack(Items.DIAMOND_SWORD))
player.addItem(new ItemStack(Items.BREAD, 16))

"Gave you a starter kit!"
```

#### Kotlin (needs the add-on): spawn particles around the player
```kotlin
import net.minecraft.core.particles.ParticleTypes
import kotlin.math.cos
import kotlin.math.sin

for (i in 0 until 24) {
    val angle = Math.toRadians(i * (360.0 / 24))
    val x = player.getX() + cos(angle) * 1.5
    val y = player.getY() + 1.0
    val z = player.getZ() + sin(angle) * 1.5
    world.addParticle(ParticleTypes.HAPPY_VILLAGER, x, y, z, 0.0, 0.03, 0.0)
}

"Spawned"
```

#### JavaScript: report your position
```javascript
m0.message("You are at " + m0.placeholders("{player.x} {player.y} {player.z}"));
"Done";
```

More examples (Groovy, Kotlin and JavaScript versions of each) are in the mod jar under `example_scripts/`. Put your own scripts in `config/m0-dev-tools/scripts`.
