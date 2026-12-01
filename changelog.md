# Changelog

Version names follow `j<java>-mc<minecraft>-<version>`. Dates are when the version was set in the project.

## 2.3.0-BETA - `j25-mc26.3-2.3.0-BETA` (2026-12-01)

### New
- **Schematics** (workbench "Schematics" tab, or `//litematic`): save the WorldEdit selection as a `.litematic` file
  in the `schematics` folder (shared with Litematica), load files, place, move, rotate and mirror them, see missing
  blocks as translucent ghosts with mistakes outlined, view one layer at a time and list the materials. Pasting needs
  the mod on the server and operator rights, is limited to 262,144 blocks and can be undone with `//undo`. Entities
  are not saved or pasted. `.schem` files (WorldEdit) can be loaded, and saved by giving a name ending in `.schem`.
- **Adjust a placement while looking at it**: loading from the workbench (or "Adjust", `//litematic adjust`, or a
  bindable key) opens a small side panel over the clear world. Nudge it relative to where you face (arrows, PgUp /
  PgDn or scroll; steps of 1, 5 or 16), turn it either way, mirror it, change layers, bring it in front of you or
  onto the block you look at, paste or revert. Drag to look around and keep moving with your movement keys.
  Utilities > Schematics in the ClickHUD and Module Browser has the same actions.
- **Easy place and printer** for schematics (module browser, Settings > Schematics, or bindable keys; off by default).
  Easy place puts the right block, turned the right way, when you right-click a ghost block; the printer builds the
  placement around you from your inventory. Both use normal reach and need something to place against. On multiplayer
  the server needs the mod.
- **WorldEdit clipboard**: `//copy`, `//paste` (`-a` leaves out air), `//rotate`, `//flip`, `//preview` and
  `//clearclipboard`, with a ghost of what would be pasted that follows you. Pasting needs the mod on the server and
  operator rights, and `//undo` reverts it.
- **More Tweaks toggles**: fire, underwater and freeze overlays, nausea effects, screens staying open in portals,
  portal sound, all particles, block entities, beacon beams, dead mobs, armor stands and falling blocks. All of them
  are also listed under Utilities > Tweaks in the ClickHUD. (Boss bar, scoreboard and effect icons are hidden in
  Settings > HUD Tweaks.)
- **Creative no-clip** (Movement category, Settings > Tweaks or a bindable key): fly through blocks. On multiplayer
  the server needs the mod.
- **New placeholders** for HUD elements and macros: `{server.tps}`, `{server.mspt}`, `{server.mobcap}`,
  `{server.mobcap.<category>}` (with `.count` / `.max`), `{client.packets_in}` and `{client.packets_out}`. Tick times
  and mob caps need the mod on the server and operator rights; without them the tick rate is an estimate.
- **Pickup feed**: now shows what you actually pick up (items, arrows, experience) instead of every inventory change,
  which is still available as "All Gains". New styles (classic, card, compact, minimal), slide and fade animations,
  combining, inventory totals, rarity colours, hidden items and hiding in creative.

### Changed
- **WorldEdit selection types**, as in WorldEdit: `//sel cuboid|extend|poly|ellipsoid|sphere|cyl|convex`. Edits
  follow the shape; `//copy`, schematics and `//materials` still use the bounding box. Poly and convex edits need
  2.3.0 on the server too.
- **Selection labels and looks**: width, height, length, block count and radius are written on the selection. Colour
  themes, hex colours and switches for labels, grid, corner line and corner boxes are on the new Selection tab of the
  Debug Draw editor (`//cui`, or Utilities > WorldEdit in the ClickHUD).
- **Redesigned Debug Draw editor**: a shape list with colours, a form that only shows what the chosen shape uses,
  "Here" and "Look" buttons for both positions, colour swatches and duration shortcuts.
- **Spawner activation range** in Range Overlays: the 16 block sphere (green while a player activates it), the spawn
  box and your distance. The mob spawn spheres now have labels.
- **Cleaner chat messages** across the mod, with highlighted commands; `/draw help` and `/waypoint list` are compact,
  clickable pages (waypoints nearest first).
- **MidnightLib is no longer needed.** All its settings are in the workbench's Settings page, with new "Config" and
  "Schematics" categories. The settings file is the same, so existing settings are kept.
- The world map zooms out much further (down to 0.03x, depending on the window size).
- The HUD canvas toolbar lost its "Preset" label and stays on one row when it fits.

- **Layout on small windows and large GUI scales**: below 400 GUI pixels the Workbench sidebar becomes an icon strip
  (names on hover), toolbars in the Packet Inspector and Redstone Timeline wrap, and the Schematics page, Debug Draw
  editor, HUD editor and several pages were rearranged to fit 320 x 240. Pages with fixed layouts (Secondary Chat,
  Panel editor, Xray, Script editor, Keyboard) now lower the GUI scale while open until they fit, and every themed page
  keeps at least the room automatic GUI scale gives. The HUD canvas keeps your real scale.
- **Waypoints** has an on/off switch in the module list (Movement) and rows to add, open the manager and list.

### Fixed
- The biome border overlay no longer slides around as you walk (its grid is fixed to the world), and its Radius, Height
  and Cell rows now change the right setting.
- A WorldEdit selection one block thick no longer repeats its grid lines far below or beside the selection.
- The mob spawn and despawn spheres are centred on your feet, as the game measures them, not on your eyes.
- The cylinder and sphere selection previews match the blocks that get edited when the sides differ.

## 2.2.0-BETA - `j25-mc26.3-2.2.0-BETA` (2026-12-01)

### New
- **Minimap** (off by default: enable it in the module browser or bind "Toggle Minimap"). Round or square, rotating
  or north-up, 0.5x-8x zoom (`=` / `-`), compass, waypoint and death markers, players, mobs and items, chunk grid,
  slime chunks (singleplayer), cave mode, and lines for coordinates, direction, biome, light and time. Move, resize
  and style it on the HUD canvas. Shapes: circle, rounded square, square, octagon, hexagon or diamond. Direction
  letters can show all four, only north, or none. Mobs can be dots or their heads (made from their own models and
  textures, so resource packs apply), with dropped items as item icons.
- **World Map** (`H`): explored terrain is saved per server or world, dimension and surface/cave layer. Drag to pan,
  scroll to zoom, right click to create, rename, track or delete waypoints, teleport or copy coordinates; searchable
  waypoint list sorted by distance; chunk and region grid; PNG export to `screenshots/`. It records while the World
  Map (on by default) or Minimap module is enabled; data is kept in `m0-dev-tools/map/` in the game folder.
- **Textured world map view** ("View: Textured"): the explored world from above with real block textures, biome
  tints, water depth, plants and shadows, updating while it is open. Zoomed far out it uses the textures' average
  colours.
- **World map overlays** ("Overlays" button): slime chunks, structures like in a seed viewer (hover for name and
  coordinates, right click to add a waypoint, teleport or copy; each kind can be switched off), a biome map that
  also covers unexplored land, players, mobs and items (heads or dots), mob spawn ranges, world spawn, waypoints and
  the chunk grid.
  - In singleplayer they use the game's own world generator, so they are exact.
  - On servers, enter the world seed (Overlays > Seed; remembered per server). Biomes, slime chunks and structures
    are then estimates for vanilla world generation. Mobs still need the Entity Radar opt-in.
  - Mineshafts, buried treasure and nether fossils are off at first. Very dense kinds only show zoomed in.
- **New element settings panel on the HUD canvas**, replacing the old popups: a side panel with Content, Style and
  Layout tabs, switches, sliders, a colour picker with presets and RGBA sliders, an anchor grid, search suggestions,
  Revert and Delete. Changes show on the canvas as you make them, and elements can still be dragged while it is open.
  The minimap's settings are in it too. The "Add element" popup explains each element.
- **Death waypoints**: dying leaves a marker (the last 5 per world), removed when you get back to it.
- On multiplayer servers, mobs and players on the maps need the Entity Radar opt-in, and cave mode (also in the
  Nether) needs the X-Ray opt-in.
- New default keys: `H`, `=` and `-`. Rebind them if your macros already use them.
- **NeoForge support** (26.3.0.118+). Fabric and NeoForge jars are built from one shared code base; both need
  MidnightLib. Settings files and network channels are the same on both loaders.
- `/m0info`: mod, Minecraft, loader and Java versions, which script engines are present and which server-side features
  the current server offers, with a button that copies the report.

### Changed: scripting (check your scripts)
- **Much smaller download**: the mod is about 11 MB (2.1.1 was 64 MB).
- **Kotlin scripting is now a separate add-on** (`M0-DevTools-Kotlin-…`, about 62 MB). Without it, running a `.kts`
  script shows a download link in chat, and new scripts default to Groovy. The example automation script is now
  `heartbeat.groovy`; rules that name `heartbeat.kts` need the add-on or a new target.
- **JavaScript now runs on Rhino instead of GraalJS.** `Java.type('a.b.C')` still works, `const` still works inside
  loops and in `for (const x of list)`, and `m0.print(5)` still shows `5`. **Some existing `.js` scripts may need
  changes**:
  - `Java.from`, `Java.to` and `Java.extend` are gone.
  - Functions created inside `for (let i ...)` all see the final `i`: copy it with `let` or `const` inside the loop
    body.
  - Whole numbers reach Java methods that take any object as decimals: `String.format` needs `%.0f`, not `%d`.
  - Classes, `async` and spread in calls (`f(...args)`) are not supported. Reassigning a `const` is not reported.

### Fixes
- Lines drawn in the world (waypoint beams and markers, borders, boxes and other overlays) wobbled and warped as the
  camera moved.
- Waypoint names, distances and coordinates in the world were invisible. They now show, at the same size from near
  and far.
- `/waypoint delete` and the other sub commands were not suggested in worlds where you may use vanilla's
  `/waypoint`. Waypoint ids are now suggested too (type part of the name).
- JavaScript and Kotlin scripting did not work in the released jar, which lacked most of the libraries they need.
- JavaScript callbacks that run after the script returns, such as `server.execute(() => ...)`, did not run. The bundled
  "place diamond block" example reported success without placing the block.
- Freecam and camera paths: clicking while the crosshair rested on your own player got you kicked for attacking an
  invalid entity.
- The command block UI settings screen crashed when opened outside of a world.
- The mod's own WorldEdit commands made it think the real WorldEdit was installed, so with default settings `//set`,
  `//undo` and the others stopped working after joining a world.
- Entity Radar counted some mobs (slimes) as both passive and hostile, showing a negative neutral count, and its Radius
  slider in the module browser had no effect. The radius range there is now 16-256, matching the config.
- The server no longer sends the mod's packets to players without it, and the client no longer sends block data
  requests to servers that cannot answer them.
- Scripts and Automation tabs: buttons, labels and help text no longer overlap or spill out of their panels in small
  windows or at larger GUI scales.
- The ClickGUI shows key names (`;`, `Left Alt`) instead of internal ids such as `key.keyboard.apostrophe`.

## 2.1.1-BETA - `j25-mc26.3-2.1.1-BETA` (2026-11-16)

### Fixes
- Scope WorldEdit history to each server instance and bound edit and history memory usage.
- Process WorldEdit edits, undo, redo and rollback incrementally; reject oversized and out-of-height regions.
- Prevent stopped scripts from executing queued client actions and discard delayed macros on disconnect.
- Reject stale item edits and wait for server confirmation before marking an item saved.
- Send Action Runner offhand swaps to the server.
- Identify singleplayer locations by save directory so worlds with identical display names stay separate.

## 2.1.0-BETA - `j25-mc26.3-2.1.0-BETA` (2026-10-19)

### New tools
- **Chest Finder** (Chest Tracker style): remembers what was in every chest, barrel, shulker box, hopper, furnace, ... you open, per world and dimension (items inside shulker boxes count too). `/finditem <item>` lists where it is with distances and highlights the containers through walls with a pointer to the nearest one; `/finditem gui` (or a keybind) opens a searchable item grid. `/finditem forget`, `/finditem clear`. Broken containers are forgotten automatically.
- **Freelook**: hold Left Alt (or set it to toggle) to look around your player in third person while it keeps facing and walking the same way.
- **Tick Controls**: keys for vanilla `/tick freeze`, `/tick step <n>` and slower tick rates, with a HUD badge while the game is frozen or slowed. Needs permission to run `/tick`.
- **`/glow <type|hostile|passive|items|players|all> [color]`**: client-side glowing outlines for entities; only you see them.
- **Status HUD canvas element**: armor or held-item durability (percent, remaining or both; vertical or horizontal), active effects with timers that blink before they run out, or a durability alert that only shows when gear is low.

### Improvements
- Redstone Timeline: Freeze / Step / "Freeze on change" buttons. "Freeze on change" freezes the game on the next signal change so you can step through it tick by tick.
- `/scanblocks <radius> <block>` outlines every match in the world for 10 minutes (mined blocks disappear), with a line and HUD arrow to the nearest one; `/scanblocks clear`.
- `/math`: variables (`/math x = 5*64`, `ans`, `px py pz`), Minecraft units (`3 stacks + 5`, `2.5 min`, `300 nether`) and conversions (`3000 in stacks`, `1200 ticks in s`, `px in nether`). `/math vars`, `/math clear`.
- Command completion: SNBT keys and values in `/summon` and `/data merge` (picked by entity type or what you're looking at, using 26.x names like `equipment` and `active_effects`), NBT paths in `/data get`, and common values for item components (`/give @s diamond_sword[rarity=`).
- Packet Inspector: packet sizes, in/out bandwidth and packets-per-second graphs, a pinned packet type graph, "Most bytes" list and `/packets stats`. `/packets pin`, `/packets unpin` and `/packets export` are back.
- Module Browser: number settings are sliders; drag, scroll over them (Shift = ×10) or click the value to type one (radius, distance, reach, gamma, zoom FOV, GUI scale, flash alpha).
- Chest Finder: clicking an item in `/finditem gui` opens a preview of every remembered container holding it (with the whole remembered contents, expandable with +/−, scrollable, with "last seen" ages). Click a container to highlight it for five minutes, or press Enter to highlight them all.
- Chat Highlights: every message is matched under a 50 ms budget. A rule that takes too long (catastrophic regex backtracking) is skipped and logged once instead of freezing the game.
- Automation regex matching uses the same shared time limit helper.
- Config and data files (automation, camera paths, secondary chat, highlights, held light, HUD canvas, HUD tweaks, macro panel/HUD, mob drops, pickup feed, scripting, X-Ray, recent files, ...) are written atomically, so a crash while saving can no longer leave a half-written file.
- Script editor internals split into separate completion, validation, naming and text helpers; Macro Workbench (Automation tab, script highlighting, vanilla HUD preview) split into smaller classes. No behaviour change intended.
- Script editor: restyled to match the mod's theme, Ctrl+E recent files (Ctrl+E, Enter flips back to the previous file), `m0` completions show what each helper does, completions use real parameter names.

### Fixes
- JavaScript scripts failed with a host access error on the shared engine. Scripts now run on the GraalJS Polyglot API with one shared engine.
- Get Data / Quick Edit SNBT editor: typing did nothing on 26.3 (text input was never started), and resizing the window wiped edits in progress. Both fixed; the path field no longer steals focus on open.
- `m0.print` (used by the docs and snippets) didn't exist; it now writes to the script console.

### Build and project
- `docs/module-catalog.md`: a module list generated from the module registry by `scripts/generate-module-catalog.py`.
- Gradle cleanup (duplicate and unused repositories, dead configurations, duplicate loom block) and `System.out` calls replaced by logger calls.
- CI: current Gradle wrapper validation and setup actions with caching, runs on `ubuntu-latest`, builds only `main` and tags (no double builds for PRs), cancels superseded runs, uploads test reports on failure.

## 2.0.0-BETA - `j25-mc26.3-2.0.0-BETA` (2026-10-17)

### Minecraft 26.3
- Updated to Minecraft 26.3 and Java 25.
- Macro and script key bindings saved by 1.21.x builds (old GLFW key codes) are converted automatically when loaded, and a `.pre-26.bak` backup of the old file is kept. Saved files now carry a format version.
- New flat dark theme for every screen (buttons, text fields, panels); the Macro Workbench uses sidebar navigation.
- Overlays use the new 26.x render pipeline (rendering is prepared on the game thread and submitted on the render thread).

### Default key changes
Defaults no longer clash with vanilla 26.3 keys or with each other. Your own saved bindings are not changed. If you used the old defaults, rebind in Options → Controls.

| Action                                  | Old | New     | Reason                                                           |
|-----------------------------------------|-----|---------|------------------------------------------------------------------|
| Open Module Browser                     | `O` | `N`     | vanilla Friends List is `O`                                      |
| Toggle Secondary Chat                   | `P` | `Y`     | vanilla Social Interactions is `P`                               |
| Open Entity Radar Screen                | `L` | `R`     | vanilla Advancements is `L`                                      |
| Zoom (hold)                             | `C` | `Z`     | vanilla "save hotbar" activator is `C`                           |
| Open Macro Workbench (Keyboard)         | `U` | unbound | `U` is Freecam; the Keyboard tab is in the Macro Workbench (`M`) |
| Better Command Block UI: area selection | `;` | unbound | `;` is Command History                                           |

- Mod hotkeys are ignored while F3 is held, so vanilla F3+key debug shortcuts (F3+N, F3+B, ...) never also trigger a mod action.

### ClickHUD and modules
- Redesigned ClickHUD:
  - Themed panels with enabled/total counts per category
  - Switches instead of ON/OFF text
  - Settings shown as a label with a colored value; action settings marked with ↵
  - Key hints shown under the panels
- Long lists scroll (with a scrollbar) instead of running off the screen.
- Held arrow keys repeat; PgUp/PgDn/Home/End jump; each category remembers its selected module.
- ClickHUD no longer reacts to arrow keys while a screen (chat, inventory, ...) is open.
- Module Browser:
  - Settings panel on the right that you change with the mouse
  - Toggle switches and favourite stars
  - Opens on the module highlighted in ClickHUD
- Module on/off states and settings are saved between launches and restored when you join a world. Modules that need server opt-in are never switched on automatically.
- Favourites (Right Shift in ClickHUD, ★ in the browser) get their own category.
- Profiles: `/m0profile save|load|list|next`, plus a "next profile" keybind.

### New tools
- **Redstone Timeline**:
  - `/rstimeline start [radius]` records every redstone component around you, tick by tick; `/rstimeline` opens a logic-analyser view
  - Hover for signal and pulse length; click to set a mark that snaps to signal edges and measures the span to the cursor
  - Drag to pan; Copy the recording as CSV
  - The recording area and watched components are outlined in the world
- **Redstone Timeline HUD canvas element** shows the busiest components live (rows, time window, labels and colour are configurable).
- **Range Overlays**: beacon and conduit reach, spawn chunks (`/ranges spawnradius`), random-tick ring, 24/32/128 mob spawn spheres, `/ranges pin`.
- **Debug Views**: collision vs. walk-through shapes, heightmaps, block entities (counts per type, busiest chunk) and fluid levels with flow arrows (`/debugview`).
- **Portal Linker**: remembers nether portals and shows where the one you stand in leads; warns about mismatched return portals (`/portal`).
- **Packet Inspector**: browse sent/received packets with filters, `/packets top`, pin a packet type to graph it, export a log.
- **Ruler**: mark two blocks for size, block count, area and distance.
- **Farm Rate Meter**: `/farmrate start [radius|selection]`, `/farmrate inventory`, items per hour, last 5 minutes, CSV copy.
- **Placement Restriction**: plane, face, column or line placement while holding right-click (`/placement`, keybind).
- **Chat Highlights**: colour words or regex matches in chat, optional ping, `{me}` for your name (`/highlight`).
- **Command history search**: Ctrl+R in chat for fuzzy search of earlier commands.
- **Quick Edit** (`/getdata quick`): edit entity name, health and flags or block state properties; shows the exact commands first.
- **Camera path recording**: `/camera record [seconds]` turns a flight into a camera path.
- **Freecam**: saved camera spots per world (`/freecam save|go|list|clear`), "control player" mode, `/freecam speed`, optional turn-off on damage.
- **`//materials`**: counts every block type in the WorldEdit selection, with stacks and shulkers; `//materials copy` for CSV.
- Chunk Border Overlay can show region file borders and the current `r.X.Z.mca`.
- Light Overlay "Spawn spots" mode (red = any time, yellow = at night).
- Waypoints:
  - Beams and a HUD arrow (`/waypoint track`)
  - Overworld waypoints shown in the nether (÷8) and back
  - TP uses `/tp` when you have permission
  - Saved per server or world (`/waypoint claim` for waypoints from older versions)

### Scripting and automation
- Script editor is now a small IDE:
  - Tabs, find/replace, go to line or symbol, line operations
  - Auto-closing brackets, better highlighting, problem markers
  - Snippets (Ctrl+J), formatter (Ctrl+Shift+F), console tab, status bar
- Scripts run with a 5 s limit on the game thread; `// @async on` runs them in the background (2 min limit). `/runscript stop`, `/runscript running`.
- New `m0` script helper: `message`, `actionbar`, `chat`, `command`, `placeholders`, `macro`, `sleep`, `sync`, `checkCancelled`.
- Macro Workbench Scripts tab: list with preview, run, stop, key binding, rules that use the script, console, "+ New script".
- Automation:
  - Regex matching with capture groups (`{event.group1}`, named groups)
  - `/automation test` explains a rule step by step; `/automation template` adds ready-made rules
  - New SHOW_MESSAGE action
  - Folders, plus export/import through the clipboard (imported rules that run things start switched off)

### Data tools
- Item data editor: Save shows what changed before sending; undo.
- SNBT editor: undo/redo, format/compact, auto-indent, bracket matching, line numbers, error line and column.
- `/getdata` server side: block data is only sent to players with permission level 2 (or the singleplayer owner), only for loaded chunks, and requests are rate limited.

### Fixes
- Redstone Overlay: labels on repeaters, comparators, torches and other components were drawn flat on the block and hidden under its torches. They now float above the block, face the camera and have a dark backing. Repeaters also show when they are locked.
- Structure Bounding Boxes never showed anything (servers don't send structure data). They now work in singleplayer, with structure pieces and name labels and settings for radius, pieces and labels. On servers the module says it isn't available.
- Held Light caused big frame drops: every 2 blocks of movement it marked about 2.5 million block updates for rebuilding. It now rebuilds only the chunk sections the light reaches.


## 1.3.0-BETA - `j21-mc1.21.11-1.3.0-BETA` (2026-06-22)
- Secondary chat:
  - Customisable settings and window management
  - Tabs with per-tab routing
  - Better mouse handling and message selection
- Pick block picks the best hotbar slot.
- WorldEdit module: command registration and configuration options.
- Fix: item pickup notifications for damaged items were split into separate entries.

## 1.2.0-BETA - `j21-mc1.21.11-1.2.0-BETA` (2026-06-14)
- WorldEdit module: command queue, selections, undo/redo, regions with selection shapes, masks and block targets.
- Mob drop tracking (`/mobdrops`) and camera control improvements.
- Removed unused dependencies; fixed a button reference in the Macro Workbench.

## 1.1.0-BETA - `j21-mc1.21.11-1.1.0-BETA` (2026-06-12)
- Automation module: event-based rules, commands and rule management; new events for world leave, player death, weather and level changes.
- JavaScript scripting support with example scripts.
- Mob AI Visualizer and `/mobai` debugging commands.
- `/itemdata` item data management with sync and commands; `/getdata` target view, actions, NBT editing and colour support.
- HUD Tweaks module; vanilla HUD elements on the canvas (move, scale, live previews).
- Server-side opt-in for modules that count as cheats (Xray, Reach, Instant Break, Freecam, Entity Radar).
- Xray: block cache and faster chunk scanning.
- Macro UI components (text fields, toggles, selection lists).

## 1.0.0-BETA - `j21-mc1.21.11-1.0.0-BETA` (2026-06-04)
Version numbers restarted at 1.0.0-BETA.
- Better Command Block UI integrated.
- Mouse Tweaks, Hunger Tweaks and Bridging Tweaks modules.
- All default keys collected in one keybind catalog.
- Script renaming and better suggestions in the script editor.
- Fix: secondary chat settings modal.

## Pre-beta builds (Minecraft 1.21.11)

### 2.2.0 - `j21-mc1.21.11-2.2.0` (2026-06-02)
- Tweaks module (hide particles, offhand, fog, rain, sounds, camera shake and bobbing, permanent sneak/sprint, ...).
- Fast Block Placement and Reach modules.
- HUD canvas: inventory element, layers (z-index), placeholder catalog.

### 2.1.0 - `j21-mc1.21.11-2.1.0` (2026-06-01)
- Held Light module and new HUD layout options.
- Async script execution and script execution modes.
- Entity model rendering on the HUD; script editor improvements.
- HUD rendering moved to Fabric's HUD element registry; ClickGUI renamed to ClickHUD; Freecam fixes.

### 2.0.0 - `j21-mc1.21.11-2.0.0` (2026-05-28)
- HUD canvas element types: icons, bars, values, lists, shapes and state badges.
- Compass arrow placeholders, better item id suggestions.
- Watson / CoreProtect module.
- Custom render layers, camera handling improvements, data sync.

### 1.0.6 - `j21-mc1.21.11-1.0.6` (2026-05-18)
- Updated to Minecraft 1.21.11.
- Macro HUD overlay.

## Minecraft 1.21.4 builds

### 1.0.4 - `j21-mc1.21.4-1.0.4` (2026-01-24)
- Action Runner module with client and server commands.
- Waypoints: management GUI and rendering options.
- Command Block and Redstone Update Order overlays.
- Message history; faster multiplayer server pinger.

### 1.0.3 - `j21-mc1.21.4-1.0.3` (2026-01-05)
- ClickGUI with categories and per-module settings.
- UI Utilities module and other module tweaks.

### 1.0.2 - `j21-mc1.21.4-1.0.2` (2026-01-04)
- NBT get command.
- Secondary chat: options to reset transparency on hover and to disable transparency while chat is open.

### 1.0.1 - `j21-mc1.21.4-1.0.1` (2025-12-31)
- Secondary chat: smaller resize handle; position and size are saved once you finish dragging.
- Config toggles are saved.

### 1.0.0 - `j21-mc1.21.4-1.0.0` (2025-12-30)
- Initial release.
