# M0-Dev Tools
M0-Dev Tools is a client-side toolbox for Minecraft modders, builders, and technical players, available for Fabric and NeoForge. It combines overlays, HUDs, macros, scripting, movement helpers, command tooling, and debugging utilities in one mod.

## Feature overview
### Visual overlays and inspectors
- Light level, redstone power, redstone update/BUD overlays
- Slime chunk, biome border, chunk border, and structure bounding overlays (structure boxes need singleplayer: servers
  don't send structure data)
- Command block overlay
- Block inspector / WAILA-style block text
- NBT info HUD, NBT tooltips, shulker preview tooltips
- Entity radar and health bars
### Building, movement, and utility modules
- Xray, instant break, fast block placement, reach
- Inventory move, mouse tweaks, bridging tweaks
- Fullbright, held light, zoom, freecam
- Minimap, world map, waypoints and quick teleport
- Hunger tweaks and dynamic FPS
### Chat and workflow helpers
- Secondary chat with addon/replacement render modes, draggable multi-window custom chat, tabs, per-tab regex routing, unread indicators, timestamps, and compact repeated messages
- Command history and message history
- Better command block UI integration
- UI utilities for packet send/delay and screen behavior helpers
- Client layout (experimental, off by default): shrinks the game view to leave margins, with left and right docks of live pages (modules, nearby entities, command and message history, waypoints, your own pages), resizable by dragging
### Macros, scripting, and automation
- Macro manager and keybind workflows
- Macro workbench canvas/editor
- Placeholder system and provider extension points
- Script execution: Groovy (`.groovy`) and JavaScript (`.js`) built in, Kotlin (`.kts`) with an add-on
- Rule-based automation engine (`/automation`)
- Action runner command set
### Debug/admin tools
- `/draw` shape/debug rendering tools
- `/getdata` block/entity data inspection
- `/itemdata` item component inspector/editor
- Watson/CoreProtect-style tracking helpers
- `/packide` datapack and resource pack editor: commands checked by the game, forms checked by its codecs, a model and
  pixel editor, NBT and jigsaw tools, dialogs and glyph fonts, working on servers that have the mod
- `/selectorxray` shows what an entity selector matches and why the others do not
## Project layout

| Directory | Contents |
|---|---|
| `core/` | Logic that needs no Minecraft: config, scripting, automation, formats and the datapack editor. |
| `platform/` | Loader-neutral events, commands, networking and client services that each loader implements. |
| `common/` | Everything bound to the game: modules, screens, mixins, assets and unit tests. Compiled against vanilla Minecraft; no loader APIs. |
| `fabric/` | Fabric entrypoints, platform adapters, `fabric.mod.json`, the access widener and the Fabric client game tests. |
| `neoforge/` | NeoForge entrypoints, platform adapters, `neoforge.mods.toml`. |
| `addons/kotlin/` | The Kotlin scripting add-on, one project per loader. It packages libraries and holds no mod logic. |
| `gradle/loader.gradle.kts` | Build logic shared by the two loader projects (common sources, bundled script libraries, self test). |

- Common code reaches the loader only through `me.m0dii.platform` (events, client commands, networking, HUD layers,
  key mappings). Each loader implements the interfaces in `me.m0dii.platform.services` and registers them under
  `META-INF/services`.
- Common entry points: `me.m0dii.M0DevTools.init()`, `me.m0dii.M0DevToolsClient.init()` and
  `bettercommandblockui.main.BetterCommandBlockUI.init()`.
- Mixins: `common/src/main/resources/m0dev.mixins.json` and `bettercommandblockui.mixins.json` (used by both loaders).
- Anything that opens a vanilla member must be listed in both `fabric/src/main/resources/m0dev.accesswidener` and
  `common/src/main/resources/META-INF/accesstransformer.cfg`; a unit test fails if they differ.
- The NeoForge mod id is `m0_dev_tools` (hyphens are not allowed there). Assets, config files and network channels use
  `m0-dev-tools` on both loaders.
- Module packages are documented in `docs/module-catalog.md`.

## Installation
1. Download the jar for your loader (`M0-DevTools-fabric-…` or `M0-DevTools-neoforge-…`) from GitHub Releases, or build
   from source.
2. Fabric also needs Fabric API. No config library is needed (MidnightLib is no longer used).
3. For Kotlin (`.kts`) scripts, also download the add-on for your loader (`M0-DevTools-Kotlin-fabric-…` or
   `M0-DevTools-Kotlin-neoforge-…`). It is about 62 MB, so it is separate from the 11 MB mod.
4. Put the jars in your Minecraft `mods` folder and launch.

## Build from source
Windows:
```powershell
.\gradlew.bat build
```
Linux/macOS:
```bash
./gradlew build
```
Both release jars are written to `build/libs/`.

Run a development client with `./gradlew runFabric` or `./gradlew runNeoForge`. Run directories are
per loader (`fabric/run`, `neoforge/run`).

## Releasing
1. Set `mod_version` in `gradle.properties` and add a `changelog.md` section whose heading names it in backticks.
2. Commit, then push a tag with exactly that name:
   ```bash
   git tag j25-mc26.3-2.6.0-RC
   git push origin j25-mc26.3-2.6.0-RC
   ```

The `release` workflow builds and tests, then publishes a GitHub release with the Fabric and NeoForge jars and both
Kotlin add-ons, using the changelog section as its notes. Versions containing `ALPHA`, `BETA` or `-rc` are marked as
pre-releases. It does not run the in-game self tests, and it does not upload to Modrinth or CurseForge.

## Servers
The mod works as a client-only mod on servers without it, and its network channels are optional so that a server with
the mod does not require it from players. When it is installed on a server:

- `/craft`, `/ec`, `/anvil`, `/trash` and the other portable-block commands, `/mobai` and `/mobdrops` are open to every
  player, with no permission check.
- Saving item data from `/itemdata` needs creative mode or operator permission.
- WorldEdit needs operator permission (cheats on, in singleplayer), and block data requests need operator
  permission unless you are alone in your own singleplayer world.
- Editing a server's datapacks from the editor is off until the owner sets `"enabled": true` in
  `config/m0-dev-tools-datapack-editor.json`. Then a player needs permission level 4 (`minimumLevel`) or a name in
  `allowedPlayers`. Files are limited to the world's datapacks folder, with size limits, and every write and command is
  logged. Singleplayer and the LAN host never need the file.

## Usage
- Open modules from keybinds / ClickHUD.
- Configure modules in the UI.
- Use command workflows for advanced tools:
  - `/draw`
  - `/getdata`
  - `/itemdata`
  - `/automation`
  - `/runscript`
  - `/waypoint`
  - `/watson`
### Modules, favourites and profiles
- Module on/off states and settings are remembered between launches (restored when you join a world). Modules that
  need server opt-in (reach, xray, instant break, freecam, entity radar) are never switched on automatically.
- ClickHUD (`` ` ``): arrows to move (hold to repeat), PgUp/PgDn/Home/End to jump, Right for settings, Enter to toggle.
  Long lists scroll.
- Press `N`, or use **M0 Tools** in the pause menu, to open the module browser: filter or search all modules, toggle
  them, and change their settings and keys with the mouse. Opened from ClickHUD it starts on the highlighted module. Click the star to favourite. In ClickHUD, Right Shift stars the
  selected module and favourites get their own category.
- `/m0profile save <name>`, `/m0profile load <name>`, `/m0profile next` (also a keybind), `/m0profile list`.
- Default keys avoid vanilla 26.3 keys; the full list is in `description.md` and key changes are in `changelog.md`.
  Mod hotkeys are ignored while F3 is held.
### Guide, inventory and helpers
- `/m0guide` (or "Guide" in the module browser) explains the mod in game; `/m0modules` opens the browser.
- **Inventory Tools:** Sort / Store / Take in containers, middle-click to sort, `Alt+click` to lock a slot.
- **Recipe Lookup:** `R` / `U` over an item in a container, or open it from the module browser.
- **Auto Replenish**, **Auto Fish**, **Auto Replant**, **Screenshot Gallery**, and the Low Fire, Low Shield, Safe Walk
  and Instant Respawn tweaks. Check a server's rules before using automation there.

### New tools
- Datapack editor: `/packide` (or the `Open Datapack Editor` key) opens a separate window. Datapacks and resource packs have
  their own trees; `Ctrl+Space` completes, `Ctrl+Enter` runs a line, `F5` saves and reloads (the resource pack when you are
  working in one), `Ctrl+Z`/`Ctrl+Y` undo and redo, files drag between folders, and tabs drag to split the window. JSON files
  get forms, and models, textures, NBT, structures, template pools, dialogs and fonts have their own views.
  `F1` lists every shortcut. The debug map installs a showcase datapack and resource pack (`m0_editor_showcase`).
- Client layout: turn on "Client Layout Enabled" in Settings (or press `\`) to shrink the 3D view and get docks on the left,
  right or both. Pick a page with the icon strip, choose which dock each page lives in on the Layout page, and in chat drag
  a dock or margin edge to resize it (Shift snaps to 5 px, hold Ctrl to see the handle).
- Selector X-ray: `/selectorxray <selector>` (or `Ctrl+E` on a selector line in the editor) outlines what a selector matches
  and says which condition rules out each nearby entity. `/selectorxray off` stops it.
- Ruler: bind "Ruler: mark point" (or `/ruler mark`) and mark two blocks to see size, block count, area and distance.
- Portal Linker (Overlays): remembers portals you visit and shows where the one you stand at leads, and warns when the
  way back ends at a different portal. `/portal` prints it, `/portal forget` clears this world.
- Packet Inspector: `/packets` (or its keybind) opens the Packets tab in the Canvas sidebar to browse sent/received
  packets as field lists with filters (`slot:4`, `phase:config`, `dir:out`); `/packets top` for counts.
  Outgoing packets can be resent or edited, `/packets rule add|list|remove|clear` drops a packet type or stops
  recording at one, and `/packets save` / `/packets load` keep a capture to browse offline.
  `/packets pin <name>` (or the Pin button) graphs one packet type per second; `/packets export` (or Export) saves
  the log to `config/m0-dev-tools/packet-logs/` as a tab-separated file.
- Profiler (Utilities): `/m0profiler` opens a live view of which entity types, block entity types, chunks and single
  entities take the tick (server or client side); `/profiler start [seconds]`, `stop` and `report` run a timed profile
  on a server (needs the mod there and operator rights). Click a chunk or entity row to copy a `/tp` to it.
- Schematic tools (`//litematic tools`): material list that counts container and entity contents, breaks items down
  to raw materials, tracks what is missing and can be edited; a verifier that compares the world with the placed
  schematic (progress, per layer, per block, per error); palette replace (`swap`), block equivalence (`equiv`),
  vertical rotation (`tilt`), layer-limited paste and undo/redo for edits and pastes.
- Loot Viewer (Utilities): `/m0loot` shows the loot table of the block, chest or mob you look at with every chance,
  and rolls the real table thousands of times with your luck, held item and "killed by a player".
- Redstone Timeline (Utilities): `/rstimeline start [radius]` records every redstone component around you tick by tick;
  `/rstimeline` opens a logic-analyser view (hover for signal and pulse length, click to set a mark and measure
  delays in game and redstone ticks; the mark snaps to signal edges). Drag to pan, "Copy" puts the recording on the
  clipboard as CSV, and the recorded area is outlined in the world while recording. Add a "Redstone Timeline" element
  on the HUD canvas to watch the busiest tracks live. It reads what the client sees, so 0-tick pulses don't show.
- `//materials` counts every block type in the WorldEdit selection (with stacks and shulkers), `//materials copy`
  copies it as CSV.
- Chat Highlights (Chat): `/highlight add <color> <word>` or `/highlight addregex <color> <regex>` colours matching
  text, `/highlight sound <n>` adds a ping. `{me}` stands for your name (on by default). `/highlight list`, `remove`, `test`.
- Command history search: in chat press Ctrl+R and type to search earlier commands (fuzzy), Ctrl+R again for older
  matches, Ctrl+Shift+R for newer.
- Item data editor: Save first shows what changed, press Confirm to send it. Undo button / Ctrl+Z undoes edits.
- Range Overlays (Overlays): beacon and conduit reach, spawn chunks (`/ranges spawnradius <n>` to match the
  server), the 128-block random-tick ring and the 24/32/128 mob spawn/despawn spheres. `/ranges pin` keeps the rings
  at your AFK spot. The Chunk Border Overlay can also show region file borders and which `r.X.Z.mca` you're in.
- Debug Views (Overlays, next to Mob AI Visualizer): collision shapes (red) vs. walk-through outlines (yellow),
  heightmaps (green = world surface, red = motion blocking), block entities with counts per type and the busiest
  chunk, and fluid levels with flow arrows. `/debugview <collision|heightmaps|blockentities|fluids> [on|off]`.
- Quick Edit: `/getdata quick` (or "Quick Edit" in the data browser) edits an entity's name, health and flags
  (glowing, no gravity, silent, invulnerable, no AI, persistent, name visible) or a block's state properties and
  container name. It shows the exact `/data` and `/setblock` commands before sending them.
- SNBT editor: Ctrl+Z/Ctrl+Y undo/redo, Format and Compact buttons (Ctrl+Shift+F), auto-indent, closing brackets and
  quotes, bracket matching, line numbers, the error's line and column (Ctrl+E jumps there), Ctrl+arrows by word.
  Saving from `/getdata` first lists what changed.
- Placement Restriction (Utilities): while you hold right-click, blocks only go on the `plane`, `face`, `column`
  or `line` set by the first block. `/placement <mode|off>` or the "Cycle placement restriction" key.
- Farm Rate Meter (Utilities): `/farmrate start [radius|selection]` counts items that appear in a zone,
  `/farmrate inventory` counts what you pick up. Shows totals, items per hour and the last 5 minutes;
  `/farmrate copy` gives CSV. Works on any server (`/mobdrops` is the exact server-side tracker).
- Freecam: `/freecam save [1-9]`, `/freecam go <1-9>`, `/freecam list` keep camera spots per world (also keys
  "save camera spot" / "go to next saved spot"); "Freecam: control player" moves your player while the camera
  stays; `/freecam speed <x>`; freecam turns off when you take damage (setting).
- `/camera record [seconds]` … `/camera record stop` turns a flight into a camera path.
- Light Overlay has a "Spawn spots" mode (red = mobs can spawn any time, yellow = at night); the Redstone Overlay
  also shows repeater delay, comparator output and powered components.
- Waypoints: beams, `/waypoint track <id|nearest|off>` for a HUD arrow, overworld waypoints shown in the nether
  (÷8) and back, and TP uses the server's `/tp` when you have permission.
### Scripting
- Registries tab (workbench): browse every registry and tag the client knows, with `#tag` / `@namespace` search and
  `Copy command` for `/give`, `/setblock` and `/summon`.
- Scripts can live in folders. `m0.load("lib/utils")` returns another script's exports, `m0.run("name", args)` runs one
  with an `args` value, and JavaScript scripts may use `import` / `export`. The Scripts tab can pin scripts, and
  moving or renaming one updates keybinds and automation rules that use it.
- Scripts in `config/m0-dev-tools/scripts` run with `/runscript <file>`, a keybind, a HUD button or an automation rule.
- Scripts run on the game thread with a 5 s limit. Put `// @async on` as the first line to run a script in the
  background instead (2 min limit, one at a time). `/runscript stop` stops running scripts, `/runscript running` lists them.
- Every script gets an `m0` helper: `m0.message(text)`, `m0.actionbar(text)`, `m0.chat(text)`, `m0.command(cmd)`,
  `m0.placeholders("{player.x}")`, `m0.macro(id)`, `m0.sleep(ms)` (async only), `m0.sync { ... }` / `m0.call { ... }`
  (run on the game thread from an async script) and `m0.checkCancelled()` for long loops.
- The script editor has a Console tab (`m0.print(...)`, results, errors), Ctrl+Shift+R runs the selection, and
  autocomplete knows `m0` and `event`.
- Ctrl+J opens the snippet list (nearby entities, block scan, repeat with delay, ...); Ctrl+Shift+F re-indents the
  script (Ctrl+Z undoes it).
- The macro workbench (M) has a Scripts tab: every script with a coloured preview, Run (F5), Stop all, a key
  binding, which automation rules use it, and the script console. Double-click or Enter opens it in the editor,
  which returns to the workbench when closed. "+ New script" creates a Kotlin, Groovy or JS starter file.
- The script editor works like a small IDE:
  - Files open in tabs (● = unsaved); click × or middle-click to close, Ctrl+W, Ctrl+Tab to switch. Open files and
    unsaved edits stay open until you quit the game. Ctrl+N new, Ctrl+S save, Ctrl+Shift+S save all.
  - Ctrl+F find, Ctrl+H replace (Alt+C match case, Alt+W whole word), Ctrl+G go to line, Ctrl+O go to a
    function/class/value.
  - Ctrl+/ comment, Ctrl+D duplicate, Alt+Up/Down move lines, Ctrl+Shift+K delete line, Ctrl+Left/Right by word,
    brackets and quotes close themselves (and wrap a selection), Enter between brackets opens an indented block.
  - Highlighting understands block comments, multi-line strings, annotations, function calls and the built-in
    variables; red line numbers mark problems (hover for the message); a status bar shows line, column and what's
    running. F5 runs, Shift+F5 stops all scripts, the console has a Clear button.
- Kotlin scripts need the Kotlin add-on. Without it, running one shows a download link in chat. The add-on is
  versioned by the Kotlin it contains (`kotlin_addon_version`), so it only needs replacing when that changes.
- JavaScript runs on [Rhino](https://github.com/mozilla/rhino); reach Java with `Java.type('fully.qualified.Name')` or
  `Packages.fully.qualified.Name`. Classes, `async`, spread in calls, and `Java.from`/`to`/`extend` are not supported.
  The full list is in `changelog.md`.
- Groovy and JavaScript scripts can be stopped mid-loop. Kotlin scripts cannot be interrupted from outside; call
  `m0.checkCancelled()` or `m0.sleep()` inside long Kotlin loops.
### Automation regex
- `REGEX` filters and conditions match anywhere in the text (anchor with `^...$` for a full match) and respect
  "ignore case". Capture groups are available to actions as `{event.group0}` (whole match), `{event.group1}`, ...
  and `{event.group.<name>}` for named groups, e.g. `/tpaccept {event.group1}`.
- `/automation test <rule> [input]` explains step by step whether a rule would fire and what it would run, without
  running it. `/automation template` lists ready-made rules (mention ping, low health, death coordinates, low food,
  teleport-request accept). The new "SHOW_MESSAGE" action shows text only to you, optionally with a ping.
### Automation folders and sharing
- `/automation folder <rule> <folder>` (`-` to remove) groups rules; `/automation folder-on|folder-off <folder>`
  switches a whole folder. `/automation list` shows folders and how often each rule fired this session.
- `/automation export [all|<rule>|folder:<name>]` copies rules to the clipboard as JSON, `/automation import` adds
  them from the clipboard. Imported rules that run commands, scripts, macros or toggle modules are added switched
  off so you can check them first.
### Waypoints
- Minimap: enable the "Minimap" module, then place it on the HUD canvas (`K`). World map: press `H`. Both record into
  `m0-dev-tools/map/<world>/<dimension>/<surface|cave>/`; delete a folder to forget that area. The world map's
  "View: Textured" button shows block textures (areas recorded before this view existed show colours until revisited). Servers that share one
  address between several worlds (proxy networks) also share one map.
- World map "Overlays": structures, slime chunks and biomes come from the seed. Singleplayer is exact; on a server enter
  the seed under the Seed tab (saved in `map/<world>/seed.json`). Those are vanilla-generation estimates: structures can
  be missing or extra, and custom world generation (data packs, many server plugins) differs.
- On multiplayer servers, mobs and players on the maps need the Entity Radar opt-in and cave mode needs the X-Ray opt-in.
  Without it the Nether is mapped from above, which shows its bedrock roof.
- Waypoints are saved per server (by address) or per singleplayer world. Waypoints from older versions show as
  `[any world]` until you run `/waypoint claim` in the world they belong to.
- Singleplayer locations use the save directory, so saves with the same display name stay separate.
### Edit safety
- WorldEdit edits and undo/redo run over multiple ticks (up to 512 work steps or 5 ms per tick), with one
  operation at a time per server. Regions must fit within build height and the 262,144-block work limit.
  Source and undo snapshots are limited to 16 MiB each; retained undo/redo history is limited to 64 MiB per server.
  Failed or disconnected edits roll back before another edit starts. History is cleared when the server stops.
- Item saves check that the inventory slot still contains the item you opened. If it changed, reopen the editor
  to merge your changes. A save is marked complete only after the server confirms it.
- Delayed macros are discarded on disconnect, and stopping a script also prevents its queued client actions.
## Testing
```powershell
.\gradlew.bat test                      # unit tests (common)
.\gradlew.bat :fabric:runSelfTest       # end-to-end in a real client: Fabric
.\gradlew.bat :neoforge:runSelfTest     # the same scenarios on NeoForge
.\gradlew.bat :fabric:runProductionSelfTest :neoforge:runProductionSelfTest --no-parallel   # from the built jars
.\gradlew.bat :fabric:runServerSelfTest :neoforge:runServerSelfTest --no-parallel           # dedicated server
.\gradlew.bat :fabric:runClientGameTest # Fabric client game tests (screenshots)
```
Add `-PwithoutKotlin` to any self test or `runClient` to try the mod without the Kotlin add-on.
The self test (`common/src/selftest`) opens a Minecraft window, creates a world, checks that every mixin applies,
drives screens, commands, networking, input, HUD layers, every module and the example scripts, then closes the game.
Reports are written to `selftest-report.txt` in each run directory and the Gradle task fails if any check fails.

Run the production tests before a release: they load the mod the way players do, so they catch packaging mistakes
(such as a missing bundled library) that development runs cannot see.

## Requirements
- Minecraft `26.3`
- Java `25+`
- Fabric Loader and Fabric API, or NeoForge `26.3.0.118+`
## Contributing
Contributions, issues, and feature requests are welcome.
When making substantial feature changes, update the corresponding docs page in `docs/` so wiki content stays current.
## Support
When reporting issues, include:
- Minecraft version
- mod version
- relevant logs (`logs/latest.log`)
