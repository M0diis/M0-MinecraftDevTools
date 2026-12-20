# M0-Dev Tools

**A client-side toolbox for Minecraft modders, builders, and technical players, on Fabric and NeoForge.**
Overlays, maps, HUD building, WorldEdit-style editing, schematics, redstone and packet debugging, a datapack editor, scripting and automation, all in one mod.

**Version 2.7.0-RC (release candidate) · Minecraft 26.3 · Java 25 · Fabric (with Fabric API) or NeoForge**

## Highlights

- **Toggle everything from one place** - a keyboard-driven ClickHUD, a searchable module browser, saved settings and profiles
- **See what the game hides** - light, redstone, chunk, structure, range and collision overlays
- **Never get lost** - minimap, world map with textured and 3D views, waypoints and seed overlays
- **Build faster** - WorldEdit-style tools with brushes and gizmos, schematics with a verifier and printer
- **Debug properly** - redstone timeline, profiler, packet inspector, NBT and item editors, datapack editor
- **Automate it** - macros, a custom HUD canvas, Groovy / JavaScript / Kotlin scripts and a visual rule editor

## Installation

1. Download the jar for your loader (`M0-DevTools-fabric-…` or `M0-DevTools-neoforge-…`).
2. Fabric also needs Fabric API. No config library is needed.
3. Optional: for Kotlin (`.kts`) scripts, add the Kotlin add-on for your loader (about 62 MB).
4. Put the jars in your `mods` folder and launch.

## Servers

The mod works client-only on any server, and a server that has it never requires players to install it.

| What                                                                                                                                  | Needs                                        |
|---------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------|
| Most overlays, HUDs, maps, macros, scripts and tools                                                                                  | Nothing                                      |
| X-Ray, Cave Finder, Freecam, Reach, Instant Break, Entity Radar, creative no-clip, Easy Place, Printer, mobs and caves on the maps     | Mod on the server, and the server opts in    |
| `/craft`, `/ec`, `/anvil`, `/trash` and other portable blocks, `/mobai`, `/mobdrops`, saving item data                                  | Mod on the server (open to everyone)         |
| WorldEdit, schematic pasting, block data requests, server-side profiling                                                              | Mod on the server and operator rights        |
| Editing a server's datapacks                                                                                                          | Mod on the server, enabled by the owner      |

Some tools need information that servers don't send, so structure boxes and exact slime chunks are singleplayer features.

## Features

### Menus and settings

| Feature              | What it does                                                                                                                  |
|----------------------|-------------------------------------------------------------------------------------------------------------------------------|
| **ClickHUD** (`` ` ``)   | Keyboard menu over the game, so you can keep moving. Arrows to navigate, Enter to toggle, Right Shift to favourite            |
| **Module Browser** (`N`) | Also in the pause menu. Search, toggle, change settings and keys. Ctrl+click or middle-click a number to type it             |
| **Guide** (`/m0guide`) | In-game tutorial with searchable topics, your key bindings and buttons that open each feature                 |
| **Profiles**         | Module states and settings are remembered; `/m0profile save\|load\|list\|next` switches between setups                          |
| **Client layout**    | *Experimental.* Shrinks the game view to make room for resizable left and right docks: modules, nearby entities, histories, waypoints and your own pages with buttons, inputs and live placeholders (`\`) |

### Overlays and inspectors

| Feature                 | What it does                                                                                          |
|-------------------------|-------------------------------------------------------------------------------------------------------|
| **Light level**         | Light values, plus a spawn-spot mode (red: any time, yellow: night only)                              |
| **Redstone**            | Wire power, repeater delay and lock, comparator mode and output, torch states, dust update order (BUD) |
| **Chunks and biomes**   | Chunk borders, region file borders (`r.X.Z.mca`), slime chunks and biome borders                      |
| **Structure boxes**     | Villages, monuments, mineshafts, strongholds and more, with their pieces (singleplayer)               |
| **Ranges**              | Beacon, conduit, spawn chunks, random-tick ring and mob spawn/despawn spheres; `/ranges pin` for AFK spots |
| **Debug views**         | Collision shapes, heightmaps, block entities and fluid flow (`/debugview`)                            |
| **Selector X-ray**      | What a selector matches, and why everything else is rejected (`/selectorxray`)                        |
| **Portal linker**       | Where the portal you stand in leads, with a warning if the way back differs (`/portal`)               |
| **Block inspector**     | Position, light, biome, states and NBT of the block you look at                                       |
| **Entities**            | Health bars, radar with filters and click-to-teleport, `/glow` outlines, mob AI goals and paths (`/mobai`) |
| **Items and NBT**       | NBT info HUD, NBT tooltips, shulker box previews, command block contents                              |
| **Trackers**            | Item pickup feed with several styles, mob drop rates (`/mobdrops`)                                    |

### Maps and navigation

| Feature              | What it does                                                                                                        |
|----------------------|---------------------------------------------------------------------------------------------------------------------|
| **Minimap**          | Six shapes, rotating or north-up, dots or mob heads, waypoints, cave mode and info lines                             |
| **World map** (`H`)  | Saves what you explore, in map colours or real block textures. Surface and cave layers, death points, PNG export     |
| **Seed overlays**    | Structures, biomes and slime chunks on the map (exact in singleplayer, estimated from an entered seed on servers)    |
| **3D world view**    | Free camera over the generated world with structure markers, right-click teleport and a world generation timeline    |
| **Waypoints**        | Categories, beams, HUD tracking arrow, Nether/Overworld conversion, saved per server or world                        |
| **Quick teleport**   | Hop keybinds, plus `/top`, `/up`, `/asc`, `/desc`, `/thru`, `/jumpto`                                                |

### Camera and movement

| Feature                        | What it does                                                                                 |
|--------------------------------|----------------------------------------------------------------------------------------------|
| **Freecam**                    | Detached camera with saved spots, speed control and optional control of your player          |
| **Camera paths**               | Keyframe or record a flight and play it back (`/camera`)                                     |
| **Freelook, zoom**             | Orbit around your player while still walking the same way; hold to zoom                      |
| **Fullbright, held light**     | See in the dark, or get dynamic light from what you hold                                     |
| **Inventory move, no-clip**    | Walk with screens open; fly through blocks in creative                                       |
| **Autopilot**                  | Bundled **Baritone**: go to coordinates or waypoints, mine, follow, farm, explore            |
| **Action recorder**            | Record movement, looking and inventory clicks, then replay once or looped, with drift correction |

### Building

| Feature                    | What it does                                                                                              |
|----------------------------|-----------------------------------------------------------------------------------------------------------|
| **WorldEdit selections**   | `//set`, `//replace`, `//stack` and many more, weighted patterns, masks, shapes, expression generation, terrain and fluid cleanup, undo/redo |
| **Brushes and tools**      | `/brush` (sphere, smooth, gravity, paint, ...), `/tool` (tree, flood, ...) and mirrored or radial editing with `/sym` |
| **Clipboard and gizmo**    | Ghost preview, drag-to-move and rotate handles, resize a selection by dragging its faces                   |
| **Schematics**             | Load `.litematic` and `.schem`, preview as ghost blocks, view by layer, paste, Easy Place or Printer       |
| **Schematic tools**        | Material and raw-material lists, missing-item tracker, build verifier, palette swaps, tilt and layer paste |
| **Placement helpers**      | Fast placement, plane/face/column/line restriction, bridging aids, reach, instant break                    |
| **Measuring and counting** | Ruler, `//materials` counts for a selection, `/scanblocks` to find blocks nearby                           |

### Redstone, performance and world tools

| Feature                  | What it does                                                                                                   |
|--------------------------|----------------------------------------------------------------------------------------------------------------|
| **Redstone Timeline**    | A logic analyser: record components tick by tick, measure delays, freeze on change, export CSV (`/rstimeline`) |
| **Tick controls**        | Keys to freeze, step and slow the game                                                                         |
| **Profiler**             | Which entities, block entities and chunks cost tick time, live, on client or server (`/m0profiler`)            |
| **Farm rate meter**      | Items per hour from a zone or your inventory (`/farmrate`)                                                     |
| **Loot viewer**          | Every loot table entry with its chance, and a roll simulator (`/m0loot`)                                       |
| **Chest finder**         | Remembers container contents; `/finditem` shows where an item is                                               |
| **Keep Chunks**          | Keeps chunks visible after the server stops sending them (as last seen)                                        |
| **World downloader**     | Saves the chunks a server sends into a local world (`/worlddl`)                                                |
| **Chunk pregeneration**  | `/pregen` in singleplayer or as LAN host                                                                       |
| **Fast Join, Fast Quit** | Skip the loading screen; leave at once while the world saves in the background                                 |

### Data, commands and packets

| Feature                  | What it does                                                                                                  |
|--------------------------|---------------------------------------------------------------------------------------------------------------|
| **Data browser**         | Inspect and edit block and entity NBT, with quick toggles and a preview of the exact command (`/getdata`)     |
| **SNBT editor**          | Formatting, undo/redo, bracket matching and error locations                                                   |
| **Item data editor**     | Edit item components with hints and templates, review changes before saving (`/itemdata`)                     |
| **Registries**           | Browse every registry and tag, and copy `/give`, `/setblock` or `/summon` commands                            |
| **Command completion**   | SNBT keys and values, NBT paths and item components in `/summon` and `/data`                                  |
| **Command Block UI**     | Multi-line highlighted editor, from [Better Command Block UI](https://github.com/Tectato/BetterCommandBlockUI) |
| **Packet inspector**     | Filter, graph, edit, resend, drop and save packets (`/packets`)                                               |
| **UI utilities**         | Delay or send packets, save and restore screens, close without packets                                        |
| **Draw and math**        | Shapes in the world (`/draw`), calculator with variables and Minecraft units (`/math`)                        |
| **CoreProtect tracker**  | Watson-style visualisation of lookups (`/watson`)                                                             |

### Datapack and resource pack editor

`/packide` opens a full editor in its own window (singleplayer, LAN host or a server that allows it; not on macOS).

- Commands completed and checked by the game's own parser, JSON forms checked by its codecs
- Save and reload with a problem list, find and replace across files, score and storage watch, function profiler and coverage
- Visual **dialog designer** and dialog map, **glyph font** editor, **pixel** editor and **3D model** preview
- **NBT** and structure viewer, jigsaw pool assembly, loot roll simulator, templates for packs, blocks and items

### Chat

| Feature              | What it does                                                                                    |
|----------------------|-------------------------------------------------------------------------------------------------|
| **Secondary chat**   | Movable windows and tabs with regex routing, unread counts, timestamps and message copying      |
| **Highlights**       | Colour words, regex matches and your name, with optional sound (`/highlight`)                   |
| **History**          | Searchable command and message history; Ctrl+R in chat fuzzy-searches commands                  |

### Macros, HUD canvas and automation

| Feature             | What it does                                                                                                          |
|---------------------|-----------------------------------------------------------------------------------------------------------------------|
| **Macro workbench** (`M`) | Macros, a colour-coded keyboard view with conflicts, command builder, scripts and rules                          |
| **HUD canvas** (`K`)      | Text, buttons, bars, gauges, graphs, compass, crosshair, shapes, images and GIFs, inventory and status widgets, with layers, conditions and templates |
| **HUD tweaks**            | Move, scale or hide vanilla HUD elements; hunger and saturation previews                                          |
| **Placeholders**          | Live values such as `{player.x}` or `{server.tps}`, math and `if` functions, saved variables and your own definitions |
| **Automation**            | WHEN / ONLY IF / THEN rules: chat, health, items, keys, schedules and more. Regex, dry runs, history, templates, Discord webhooks (`/automation`) |
| **Action runner**         | Queued attack, use, sneak, jump, swap and command sequences with delays (`/actionrunner`)                         |

### Quality of life

- **Tweaks** - hide particles, entities, overlays and fog; mute sounds; stay in screens inside portals; permanent sneak or sprint; no hurt shake or view bobbing; lower fire and shield, safe walk, instant respawn
- **Mouse Tweaks** - drag and scroll item moving in inventories
- **Inventory Tools** - sort, store, take all and slot locks
- **Recipe Lookup** - how any item is made and used; `R` / `U` over an item in a container
- **Container Search, Auto Tool, Auto Replenish, Auto Fish, Auto Replant** - small helpers, each its own module
- **Screenshot Gallery** - browse, open and delete screenshots in game
- **Dynamic FPS** - lower frame rate while the window isn't focused
- **Update checker** - a chat note when Modrinth has a newer release
- **`/m0info`** - a copyable report for bug reports

## Default keybindings

All keys can be changed in Options → Controls → Key Binds (category "M0-Dev Tools"). Mod hotkeys are ignored while F3 is held.

<details>
<summary><b>Show keybindings</b></summary>

| Action                     | Default key             |
|----------------------------|-------------------------|
| ClickHUD                   | `` ` `` (grave / tilde) |
| Module Browser             | `N`                     |
| Macro Workbench            | `M`                     |
| HUD Canvas                 | `K`                     |
| Script Editor              | `,` (comma)             |
| Client Layout              | `\` (backslash)         |
| Command History            | `;` (semicolon)         |
| Message History            | `'` (apostrophe)        |
| Entity Radar               | `R`                     |
| Secondary Chat             | `Y`                     |
| Freecam                    | `U`                     |
| Zoom (hold)                | `Z`                     |
| Freelook (hold)            | Left Alt                |
| Fullbright                 | `J`                     |
| X-Ray / X-Ray menu         | `]` / `[`               |
| Block Inspector            | `F10`                   |
| World Map                  | `H`                     |
| Minimap zoom in / out      | `=` / `-`               |
| Watson CoreProtect         | `.` (period)            |

**Unbound by default:** Redstone, Light, Slime Chunk, Biome Border and Command Block overlays, redstone update order, waypoint actions, minimap toggle, quick teleport, freecam player control and camera spots, ruler, packet inspector, profiler, datapack editor, tick controls, chest finder, inventory tools, auto replenish/fish/replant, recipe lookup, screenshot gallery, guide, placement restriction, creative no-clip, next profile, workbench Keyboard tab and Command Block UI area selection.

</details>

## Scripting

Write scripts in the built-in editor (`,`), which has tabs, completion, snippets, highlighting and a console. Run them with `/runscript`, a keybind, a HUD button or an automation rule. Groovy and JavaScript are built in; Kotlin needs the add-on.

The `m0` helper covers chat and commands, event hooks and timers, modules, inventory, world queries, variables, small file storage, HTTP and the clipboard.

```javascript
m0.message("You are at " + m0.placeholders("{player.x} {player.y} {player.z}"));
```

```groovy
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

// singleplayer starter kit
player.addItem(new ItemStack(Items.DIAMOND_SWORD))
player.addItem(new ItemStack(Items.BREAD, 16))
```

More examples are in the mod jar under `example_scripts/`. Your scripts, images and logs live in `config/m0-dev-tools`.

## What's new in 2.7.0-RC

- **Datapack editor** with resource pack tools, dialog designer and Selector X-ray
- **World map 3D view** rebuilt on the game's own renderer, with a generation timeline
- **Client layout** (experimental) with resizable docks
- **Flat menus** across the mod's screens

See the changelog for the full history.

## Disclaimer

This started as a personal project that I decided to release publicly. It may contain bugs and unfinished features, and some features may not work with certain servers or other mods. Things can change with any update, and I may not be able to support every issue. Use at your own risk.
