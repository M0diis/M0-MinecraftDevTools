# Changelog

Version names follow `j<java>-mc<minecraft>-<version>`. Dates are when the version was set in the project.

## Unreleased

### New

- **In-game guide:** `/m0guide`, the "Guide" button in the module browser, or the chat hint. Searchable topics that
  show your real key bindings, with buttons that open what they describe. Screenshots of the
  mod's screens have numbered parts that explain themselves; step through them with the arrow keys or click to enlarge.
- **Inventory Tools** (off by default): Sort, Store and Take buttons in containers, middle-click sorting, and
  `Alt+click` locks an inventory slot against sorting, storing and dropping.
- **Recipe Lookup:** every item, how it is made and what it is used in; `R` / `U` over an item in a container. On
  servers only unlocked recipes are known.
- **Auto Replenish, Auto Fish and Auto Replant** (off by default).
- **Screenshot Gallery:** browse, open and delete screenshots in game.
- **Tweaks:** Low Fire, Low Shield, Safe Walk and Instant Respawn.
- **Reconnect button** on the disconnect screen.
- **Container Search** (on by default): `Ctrl+F` in a container dims every slot that does not match, and looks inside
  shulker boxes.
- **Auto Tool** (off by default): holds the fastest hotbar tool while you mine and switches back afterwards. Spares
  nearly broken tools.
- **M0 Tools button** in the pause menu opens the module browser ("Pause Menu Button" in Settings turns it off).
  Until you have opened the browser once, joining a world shows a chat hint with clickable "Open modules" and
  "Guide" buttons. `/m0modules` opens the browser too.
- **Mob models in Canvas icons:** an `entity_model` icon can now show any mob as well as players, sized to fit.

### Changed

- **Module browser:** category, Enabled and Favourites filters; a description for every module; all of a module's keys
  can be rebound or cleared in place; "Reset" for changed settings; feedback when a module is switched or refuses to.
  Search also finds setting values, key names and descriptions, and a better match now ranks above a favourite. Narrow
  windows show the settings as their own page instead of hiding them. It reopens on the filter and module you left.
- The module browser has "Guide" and "Settings" buttons, and an "Open" button for modules with a screen of their own.
- Closing the Macro Workbench keeps macro edits, and asks before dropping unsaved Canvas edits.
- **Datapack editor layout:** Files, Search, Registries and Game Data are side panels picked from a rail on the left,
  and a header holds the pack picker, New Content, Save, Reload and a Tools menu. A bar above the form shows the file
  kind, pack side and validity and switches between Form, Split and JSON; errors appear in a card under the editor.
  Form sections fold and stay folded, and there is a new welcome screen and new icons.
- The Canvas `entity` icon kind is gone; saved `entity` icons are converted to `entity_model`.
- **Smoother interface:** switches slide, hover highlights fade, the module browser and lists scroll smoothly, and screens
  rise into place as they open. Turn off with "UI Animations" in Settings.
- **Accent colours:** Settings > HUD picks Blue, Teal, Green, Violet, Rose or Amber.
- The sidebar highlight slides between tabs, popups rise in, copying and saving show a short notice, module categories have icons,
  and empty lists explain themselves. The Autopilot, Packet Inspector, Profiler and Registries tabs fit small windows better.
- **Client layout chat dock:** with a bottom margin of 24 or more, chat moves into it. Scroll with the wheel, click a
  line to copy it; links still ask first. Turn it off on the Layout page.

### Fixed

- **Data loss:** a config or data file that cannot be read (automation rules, HUD, variables, X-Ray blocks, camera paths,
  mob drop trackers and others) is kept as `<name>.corrupt-<time>` instead of being replaced on the next save.
- **Chat text in automation rules** is never expanded as placeholders again, so another player's message can no longer
  make a rule send your coordinates.
- Commands in macros and rules keep NBT and JSON braces, and placeholder functions take plain values: `{max(3,7)}`.
- Groovy hooks (`m0.every`, `m0.on`) no longer stop working a few seconds after the script ran.
- Waiting rule actions stop when you leave the world or turn the rule off. Action Runner lets go of sneak and jump, runs
  in delay order and takes commands with a `/`. A recording is saved when you are disconnected.
- **WorldEdit:** replaced containers no longer spill their items, the top build layer can be edited, and `//move -a` no
  longer leaves copies where source and destination overlap.
- Chest Finder forgot containers as soon as they were out of range; schematic copies with unloaded chunks now fail
  instead of having holes. Printer and Easy Place no longer overwrite the held stack in creative.
- **Datapack editor:** deleting a linked pack folder removes only the link; Replace in Files changes exactly the matches
  shown; the JSON form no longer takes the cursor while typing; image and NBT tabs follow renames, notice changes by
  other programs and are backed up when the game closes; names can change only in case.
- **Remote datapack editing:** files deleted on the server stay deleted, an editor left open cannot write to the next
  server you join, and large changes and long functions are sent in parts.
- UI Utilities goes back to normal sending when it is turned off or you disconnect, and typing in its field no longer
  closes the container. Zoom scrolling no longer changes the hotbar slot. Fullbright no longer loses your brightness
  setting. Inventory Move ignores typing in the recipe book search.
- Resizing the window no longer resets the mode buttons of the command block screen.
- The game closes normally after the datapack editor was open, instead of hanging and writing a crash report.
- Survival players on a server with the mod could create any item through the item data editor. Saving now needs
  creative mode or permission level 2.
- More settings and data files are saved in a way that a crash cannot leave half-written.
- Dragging a slider no longer rewrites the module settings file on every step.
- Pressing `Esc` while capturing a key in the Macro Workbench cancels instead of clearing the key.
- ClickHUD remembers WASD navigation, and text scales above 3 take effect.
- Inventory Move no longer walks you while you type in a text field.
- Fast Join no longer leaves the "Joining world..." screen up over the running world.
- NeoForge: the game crashed at startup in the client layout's chat mixin.

## 2.7.0-RC - `j25-mc26.3-2.7.0-RC` (2026-12-15)

Second release candidate: the datapack editor, a 3D world map and an experimental client layout, with a flatter menu look.

### New

- **Client layout (experimental, 26.3 only).** Turn on "Client Layout Enabled" in Settings (or bind "Toggle Client Layout",
  `\` by default) and the 3D game view shrinks to leave margins you set on any side. The left and right margins are
  RuneLite-style docks: a strip of icons picks a page with live content, and you can use one dock or both. Open chat to
  use them with the mouse. Off by default.
  - **Pages:** Modules (switch any module on or off), Nearby (entities around you by kind and distance), Commands (click
    to put one in the chat box), Messages (click to copy), Waypoints (click to track, click again to stop), Layout, and
    the Info page and any page you add (see below). Clicking the selected icon collapses that dock to its strip.
  - **Which dock a page lives in:** the Layout page has a row per page that steps through Right, Left and Off (Layout
    itself and custom pages cannot be turned off). A page whose dock has no width moves to the other dock, so no page is
    lost when only one dock is in use.
  - **Resize with the mouse:** in chat, drag the inner edge of the left or right dock or the top or bottom margin; Shift
    snaps to 5 px instead of 1 px. Hold Ctrl to see the grab handle. The chat input line follows the margins as they
    change.
  - **Placement:** the crosshair and hotbar sit inside the game view, while Canvas elements keep the whole-window
    positions the Canvas editor shows, so you can place one on a margin. Font size and the margins are set on the Layout
    page.
- **Editable dock pages.** The Info page and any page you add with the + on a dock's strip (it is created in that dock) can be changed from chat: press "Edit panel", then click a row to change it or use "+ Add entry". Entries are sections, text with live `{placeholders}`, buttons that send a command or message, inputs that set a `{var.name}` variable, and text areas. The dock scrollbar can be dragged.
- **Datapack editor** (`/packide`, or the unbound `Open Datapack Editor` key): a separate window for editing the
  world's datapacks, for singleplayer, the LAN host and servers that have the mod and allow it.
  - Project tree, tabs, templates for new packs and content, and highlighting for `.mcfunction` and JSON.
  - Commands are checked and completed by the game's own parser. JSON files get a form beside the text.
  - `F5` saves and reloads and lists what failed to load; `Ctrl+Enter` runs a line; `Ctrl+I` inserts what you are
    looking at. A watch panel shows the scores and storage the open files use.
  - Running and reloading need cheats. Not available on macOS. Leave fullscreen to see the window.
  - Unsaved text is kept as `<file>.unsaved` if the game is closed with the editor open.
  - Tabs can be dragged to reorder, closed with middle-click, and the tab menu has Close Others, Close to the
    Right, Close to the Left and Close All.
  - The structure 3D view is a real orbit viewer: drag to rotate in any direction, right-drag to pan, wheel to
    zoom, with axes, view presets, a layer range and a faint "hidden layers" ghost.
  - The dialog map has layout choices (fewest crossings, in opening order, circle), draws two-way links as one line,
    and lights up what a box or line connects when hovered.
    The map pans (drag empty space, or the middle or right button) and zooms (wheel); Fit puts every box in view.
  - The 3D structure view draws real block textures (toggle "Block textures"); boxes in the dialog map can be dragged
    and put back with "Reset boxes".
  - Format JSON (`Ctrl+Alt+L`) indents the open file. Roll Loot rolls the open loot table many times and lists what
    drops and how often.
  - Right-click an item definition for "Add placement function": it writes functions that place the model as a block
    (a vanilla block of the same shape for hitbox and outline, with an item display on top), remove it, and clean up
    when it is broken. Try in game then offers the commands to place it.
  - Glyph editor and dialog designer are linked: "Put in a dialog…" adds the selected glyph to a dialog's title or a
    button, and the glyph picker's "Edit this font…" opens the font in the glyph editor.
  - Text fields in the dialog designer have a ▦ glyph row builder: a line of words, glyphs and gaps edited part by part
    (reorder, duplicate, colour, "Fill" a gap to push the rest to the edge) instead of as JSON. A glyph can open a dialog
    when clicked, with a hover hint. The preview scrolls a tall dialog like the game does.
  - The showcase has a "Glyph UI demo": a control panel made of individual glyph components (tabs, buttons, dropdown,
    toggles, steppers, slider, bar) in the font `showcase:canvas`, with clickable toggles and crop buttons.
  - Find and replace in the editor (`Ctrl+F`, `Ctrl+H`/`Ctrl+R` for replace): match case, whole word and regular
    expression switches, search in the selection only (`Alt+S`), a "3 of 12" counter, earlier searches (the ⌄ button, or
    Up and Down in the box), `Enter`/`Shift+Enter`/`F3` to step, `Ctrl+Alt+Enter` to replace all.
  - Find in Files (`Ctrl+Shift+F`, the Search tab): searches every text file of the datapacks and resource packs with a
    file mask, lists matches by file, opens one at its line, and can replace in all files after asking.
  - The pack trees have buttons, menu items and a View menu entry to expand and collapse all folders.
  - The dialog preview can be zoomed (Ctrl+wheel or the Zoom box) and dragged around with the middle or right button,
    or with the left button on empty space.
  - Pane widths are remembered per kind of editor (all dialogs share theirs, all models theirs, ...), also after a restart.
  - In the dialog preview you can drag a piece's edge to change its width, drag a piece up or down to move it, double-click
    to edit its text, and drag the scroll bar.
  - New Content is a searchable list with starred favourites and a preview of the files it makes; tags ask which
    registry they are for.
  - The Game Data and Registries tabs star favourites and have "Create from…", which copies a recipe, loot table,
    function, registry entry or tag into a pack (use the `minecraft` namespace to override the game's file).
  - **Resource packs** next to datapacks (a second tree tab): new resource pack, templates for blocks, items and
    models, a **pixel image editor** for PNG textures (pencil, fill, line, rectangle, mirror drawing, palette, tiled
    preview, undo, flip, rotate, canvas size) and a **3D model preview** for block and item models, drawn as you type.
    The Game Data tab also browses the game's own textures, models, block states and language files.
  - **NBT editor** for `.nbt` files: an editable tree with undo and copy-as-SNBT, and for structure files a layer view
    from above with the jigsaw blocks marked and listed (name, target, pool, joint), plus a **3D** tab that draws the
    whole structure as coloured cubes (turn with the buttons or by dragging, zoom with the wheel).
  - **Template pool view** for `worldgen/template_pool` files: each piece with its chance, whether its structure
    exists, its size and jigsaw count, and "View piece" in 3D. **Assemble from this pool** plays out jigsaw generation
    (names and targets, facings, weights, fallback pool, levels, range, seed) and shows the result in 3D, one colour
    per piece if you like. It is a simulation: no terrain matching or processors, and not the game's random order.
  - **Colour maps** (`textures/colormap/*.png`): pick a biome or type a temperature and downfall to see the colour the
    game reads and the pixel it comes from.
  - **Keyboard and menus**: a File/Edit/Tools/View/Help menu bar shows every shortcut (F1 lists them all). In the
    file tree: Delete, F2 rename, Ctrl+D duplicate, Enter open, Ctrl+C/V copy and paste, Ctrl+Shift+C copy id.
    Ctrl+Z / Ctrl+Y undo and redo in text, forms, the NBT tree, the image editor and file operations (delete, rename,
    move, duplicate, import), so deleting does not ask first.
  - **Drag and drop**: drag files within the tree to move them (Ctrl copies), drop files from the desktop to import,
    drag a file onto any editor or field to insert its id, and drag a texture onto a model to pick the variable it
    fills (or a model to set as parent); the file is rewritten with the correct id.
  - **Suggestions** while typing in forms: model ids for `parent` and `model`, texture ids in `textures`, `#variables`
    on faces, all from your packs first and then the game. Ctrl+Space or Down opens the list.
  - **Resource pack templates come with textures**: new blocks and items get a generated 16×16 stand-in picture
    (top, bottom and side for sided blocks) plus the item definition, so they show something real straight away.
  - **Try in game…** (Tools menu, right-click an item definition, or right after creating one from a template): shows
    commands to give yourself the item (through the `item_model` component, no mod needed) or put it on the ground as
    an item display at an offset from you (default one block below), with Run and Copy buttons, a remove command, and
    a button that turns the resource pack on and reloads resources.
  - **Split view**: right-click a tab (or View menu, Ctrl+\) to split the editor right or down, any number of times;
    tabs move between panes and empty panes fold away.
  - **More resource pack templates**: six different faces, front/side/top block that faces you, slab, stairs, crossed
    plant, carpet, rod-style item, two-layer item, small cube item and a 3D item with your own boxes and hand poses.
  - **Reload (F5) follows what you are working on**: in a resource pack it saves and reloads the textures (turning the
    pack on if needed), in a datapack it reloads data packs.
  - **Image editor**: click a pixel, then Shift+click or Ctrl+click another to draw a line between them (a dashed
    preview shows it); the colours in the image are listed in a wrapping grid.
  - Window dividers show a grip, and the Snippets menu opens under its button.
  - **Drag a tab to split**: drag an editor tab over another pane and it highlights where it will land (left, right,
    top, bottom, or the middle to move it there); drop to split like in a code editor.
  - Try in game checks whether the resource pack is on, says so, and turns it on (and waits for the reload)
    before running a command, since an item whose pack is off shows as the purple-and-black missing model.
  - Model previews update as soon as a texture changes, including while you are still painting it, and when you
    come back to the window after editing the file elsewhere.
  - Cleaner look: line icons on the toolbar, menus and tree.
  - **Dialog designer** for `data/<ns>/dialog/*.json`, the game's own screens: build notices, yes/no questions, button
    menus in a grid (set the columns), forms with text boxes, toggles, sliders and choices, and dialog lists, with a
    live preview that draws the grid. Click anything in the preview to jump to its settings. **Show in game** opens
    the dialog at once (it sends the dialog itself, no reload), and **Add to pause menu** / **Add to quick actions**
    puts it on the Esc menu or the quick-actions key (keeping what is already there), and **Remove from…** lists
    what is on them and takes the ticked ones off. The game sends a dialog together with every dialog it links to, so
    Show in game switches those links off in the preview (a loop of links would crash the client); they work when the
    dialog is opened from its menu. Every dialog the designer builds is checked against the game's
    own codec in the tests. Note that dialogs, like worldgen, load when a world opens, so a new one needs the world
    to be rejoined before the Esc menu shows it. Templates: notice, yes/no, grid menu, form, pause menu button.
  - **The dialog preview looks like the game**: it uses the game's own font (with colours, bold, shadow and your
    own glyph fonts), its button, text field, slider and checkbox pictures, the warning button, real item icons and
    the game's layout (title and warning button on top, contents 30 pixels below, buttons in a grid with two pixels
    between, the exit or confirm buttons at the bottom, tall dialogs moving up to fit). It was checked against screenshots
    of the real dialogs, and you can pick the window size and GUI scale or let it fit the pane.
  - **Hover states**: the dialog preview highlights the button, slider, checkbox or text field under the mouse, the way
    the game does.
  - **Dialog map** (the Dialogs tab at the bottom, or Graph in the designer): every dialog in your datapacks as a box,
    in columns by how many steps it is from the Esc menu or the quick-actions key, with an arrow for every button, list
    or `/dialog show` command that opens another. Dialogs that point at one that does not exist are drawn red. Click a
    box to open its file.
  - **Editor showcase packs**: the debug map (`runDebugMap` on Fabric and NeoForge) installs a datapack and a resource
    pack named `m0_editor_showcase` that use every part of the editor: functions with macros, schedules, scores and
    deliberate mistakes, recipes with custom item models, loot, advancements, predicates, tags, eight dialogs that open
    each other (with an Esc menu button), a jigsaw dungeon to assemble, custom blocks and items with models and
    textures, glyph fonts, and a model that points at missing files for Check Assets. There is an "Editor showcase"
    station with the custom items on display. The world is reopened once so the dialogs load.
  - **Pretty dialogs the Canvas way**: the ✦ button next to every text field in the designer puts a glyph from one of
    your resource pack fonts into a title, label or message, and **New UI font…** makes a font with eight icons, a title
    banner and negative space in your resource pack. The preview draws those glyphs, so you can build screens with
    icons on buttons, banners over titles and coloured text, and see them as the game will.
  - **Glyph fonts** for `assets/<ns>/font/*.json`: every glyph shown as a picture with its code point, add a picture
    or a whole sheet (it hands out unused private-use characters), add the standard negative space so text can be
    moved sideways by any number of pixels, and preview any text in the font. For the selected glyph it writes the
    commands to show it in chat, the action bar, a title, a boss bar, the sidebar (title, lines and numbers), the
    TAB list (team prefix or suffix), over a head and as an item name, with an optional pixel offset, and can run them.
    Drop a texture on the font to add it. Templates: icon sheet font and title banner font, with pictures.
  - **Edit on a server** (the mod must also be on the server): `/packide` (or its key) on a server copies the world's
    datapacks to a local folder, and your saves go back to the server a moment later. Commands are checked and run by
    the server, reloads and `/reload` effects happen there, and the game's data, codec checks, scoreboard,
    profiler and Selector X-ray all come from the server. If someone else changed a file you were editing, yours is
    held back and you are asked before it replaces theirs.
    It is off until a server owner turns it on in `config/m0-dev-tools-datapack-editor.json`
    (`"enabled": true`); then permission level 4 (`minimumLevel`) or a name in `allowedPlayers` is needed. Writes stay
    inside the world's datapacks folder (no `..`, no links, size limits) and are logged. Singleplayer and the LAN
    host never need the file. Textures, models and resource packs stay on your own computer.
  - **Check Assets** looks through every resource pack for models, parents, textures and block state or item models
    that are named but missing, and lists them in Problems.
  - **Import** from another pack, a zip or a mod jar: pick files, choose the target packs, optionally rename a namespace
    (paths and `namespace:` references inside text files).
  - **The game's own codecs check your JSON** as you type (recipes, loot tables, advancements, worldgen and more), and
    "+ field" suggests the fields the game's own files use at that spot.
  - Snippets menu: run every X seconds (three ways), cooldowns, once per player, random numbers and more, with the
    values asked for. New templates for repeating timers, menus, boss bars, kill and block counters and more.
  - Scores tab: every objective and score, and with Track changes a log of each change with the function line that
    made it (double-click to open it).
  - "Draw in-game" outlines what a selector matches in the world and turns off again; the outline follows moving
    entities. Insert Target also offers the plain block id.
  - The Profile tab records function calls and the time each command takes (ms per tick, share of the 50 ms tick).
    Coverage paints the lines of open functions green when they ran and red when they never did.
- **Selector X-ray** (`/selectorxray <selector>`, `/selectorxray off`, or `Ctrl+E` in the editor): boxes the entities
  a selector matches and the ones it rejects, labelled with the condition that failed.
- **World map 3D view, rebuilt on the game's own renderer.** The "3D" button flies a free camera over the world the
  seed generates, drawn by Minecraft itself: real block models, textures, biome tints, lighting and distance, with
  structures as markers and your waypoints on top.
  - **Singleplayer: the real world.** Chunks come from the integrated server's own generator, so trees, villages and
    other structures, caves, ores and light are exact. Chunks that did not exist yet are generated for the view
    and not saved as complete chunks (neighbours the generator needs may be, as when exploring).
  - **Any seed:** with a seed entered for a server, the terrain and surface blocks are generated from the seed alone
    (no trees, caves or structure buildings), and the camera stays near you.
  - Far terrain appears first from a fast preview and is replaced by the real chunks as they finish, nearest first.
  - **Navigation:** WASD flies along the view, Space/Shift up and down, Ctrl fast, Alt slow, drag to look, right drag
    to pan, scroll to move. Speed follows the height above the ground and movement eases in and out.
- **3D view: faster, adjustable, and clickable.** The real generator now fills the near area on its own (a preview there
  only competed with it) and chunks in front of the camera come first. "View" and "Real" buttons set how many chunks
  are shown and how many come from the world's generator (the rest is the seed preview); both are saved. Right click
  teleports (where `/tp` is allowed), adds a waypoint at the block under the pointer, or opens the menu of a waypoint
  or structure marker.
- **3D view timeline** ("Timeline" button): shows what the world generator is doing while you look.
  - **What is happening:** how many real chunks are at each step (structures, biomes, terrain, features, light), the
    decoration passes of the game (lakes, ores, underground decoration, vegetation, top layer ...) with the time each takes
    and what it adds (for example "+17000 oak leaves"), what the workers are placing at this moment, the seed preview
    and whether everything is drawn. Click a chunk to see what each pass made of it.
  - **Show or hide passes one by one:** every decoration pass has a checkbox, and clicking a pass also lists the features
    inside it (oak trees, a kind of ore, patches of grass ...) with how many blocks they wrote, each with its own checkbox.
    The picture is made from a record of every block the generator wrote while it made the chunk (which pass, which
    feature, and what it replaced), so structures, trees, ores and lakes disappear completely, also across chunk
    borders. Chunks made before the timeline was opened have no record and are estimated.
  - **Stage bar:** presets on top of that: the terrain alone, up to a pass, or finished; Play steps through them.

### Changed

- **Placeholder suggestions in commands** no longer sit on the game's own list (for example the NBT keys after `{`). In a
command the placeholder list opens at the right edge above the input line and uses Ctrl+Tab and Ctrl+Up/Down, so
Tab and the arrows stay with the game's suggestions. In normal chat nothing changes.
- **Menus redesigned with sharp, flat controls.** Buttons, fields, cards, switches and tabs now use hard-edged
rectangles with a 1px edge and a faint top highlight, hover tints fade in, the selected tab or button is a solid
accent fill, and surfaces are a little deeper. The settings, schematic placement and command block screens now use
the same look. Shared pieces (windows, sections, tabs, scrollbars, badges, headers) live in `ThemeDraw`.

## 2.6.0-RC - `j25-mc26.3-2.6.0-RC` (2026-12-05)

First release candidate: the features are in place, and this version is about stability and fixes.

### New
- **Packet inspector moved to the Canvas sidebar** as a "Packets" tab. `/packets`, its keybind and the ClickGUI
  all open it there; saved captures open in the same tab.
- **Packet inspector, expanded.**
  - **Fields instead of one line**: select a packet to see its structure as an indented list, built by reflection so
    modded packets work too. Filter on it with `field:value` (`slot:4`), `phase:config` and `dir:out`; plain words
    and `minecraft:stone` style text still work.
  - **Login and configuration packets** are recorded too (shown as `[configuration]`), custom payloads show their
    `channel`, and each row shows the gap to the previous packet. The detail header shows the gap since the last
    packet of the same type.
  - **Resend and edit**: recent outgoing packets can be sent again. Click a blue field to change a simple value
    (numbers, text, true/false, enums, block positions) and Send the edited copy; Revert goes back.
  - **Rules**: `Drop type` blocks a packet type in play (sent or received), `Break on type` stops recording at the
    packet so what led up to it is kept, and the inspector jumps to it. Also `/packets rule add|list|remove|clear`.
    Rules are saved in `packet-rules.json`.
  - **Captures**: `Save` (or `/packets save`) writes a capture with the fields; `Open` (or `/packets load`) browses it
    offline, for example from a bug report.
- **Registries tab** in the workbench: browse every registry the client has, including datapack and mod entries once
  you are in a world. Entries show the tags they are in, tags list their members, and both link to each other.
  Search takes `#tag` and `@namespace`, `Untagged` lists entries in no tag, and `Copy command` gives `/give`,
  `/setblock`, `/summon` and similar.
- **Schematic printer settings**: delay between rounds, retry time, reach cap and placement order (bottom up, top
  down, nearest), plus up to 8 blocks per tick.

- **Script folders and modules**: the workbench Scripts tab shows scripts in folders (create, rename, delete, move) and
  can pin scripts to the top. Moving or renaming a script updates keybinds and automation rules that point at it.
- **Script modules**: `m0.load("lib/utils")` returns another script's exports and `m0.run("name", args)` runs one with
  arguments (`args`). JavaScript scripts can use `import` and `export` lines; error line numbers stay correct.
- **Chat tab** in the Scripts tab: recent chat lines and what you sent from it.

### Changed
- The workbench Schematics tab groups its buttons into Place, Move, Paste and Printer pages.

### Fixed
- The X-Ray pane no longer overflows short windows; the colour caption and swatches that do not fit are dropped.
- The schematic printer no longer re-solves positions it cannot place every tick.
- Hand-drawn scrollbars (lists, material and stat tables) can be dragged, and a click on the bar no longer selects a row.
- Section labels in lists no longer highlight on hover or get selected.
- Item data: an invalid component value (such as a bad enchantment) was silently turned into an empty one; it is now
  rejected with the reason. Enchantments in the older `{levels:{...}}` shape load again.
- The Get Data browser opened from Quick Edit returns to it instead of stacking another screen.
- Placeholder lines that listed several `{tokens}` showed one value for all of them; each token now has its own live value.

## 2.5.0-BETA - `j25-mc26.3-2.5.0-BETA` (2026-12-04)

### New
- **Automation editor, rebuilt.** The Automation tab now opens a new editor with the workbench sidebar and header kept
  on the left. The rule list sits on the left and the selected rule is one page that reads like a sentence: name,
  **Settings**, **WHEN** (event), **ONLY IF** (event filters), **AND** (conditions) and **THEN** (actions).
  - **Settings first**: priority, cooldown (shown as **Every N ticks** for tick rules), debounce and rate limit are
    always visible under the name, with a line that spells out the limits in force ("at most once every 3.0 s").
  - **Dropdowns instead of cycling buttons** for the event, operator, source, action type, group mode and field.
    Each has a search box and a description per entry.
  - **Suggestions while typing** (Tab completes, Up/Down choose, Esc hides): fields, block ids (`blockBelow`,
    `blockAtFeet`, `lookingAtBlock`), item ids, dimensions, true/false, event types, your macros, scripts and module
    ids, and `{placeholders}` including `{event.<field>}`.
  - **Regex tester** under every regex row: a sample text, an ignore-case switch, a Snippets list (capture groups,
    your name as a whole word and more) and a live result (MATCH with the groups, NO MATCH, or INVALID with the
    position of the error).
  - **Condition groups**: ONLY IF and AND both take nested groups. Each group is **ALL** (AND), **ANY** (OR) or
    **NONE** (NOT), so `(a AND b) OR c` is an ANY holding an ALL group and `c`. A "Reads as:" line shows the logic.
  - **At time** event with a cron-style schedule (`minute hour day month weekday`, or six fields with leading
    seconds; `*`, ranges, lists, `*/5`, `mon-fri`, `jan`). It has presets and shows the next three firing times. New
    event fields: `time`, `hour`, `minute`, `second`, `dayOfWeek`, `dayOfMonth`, `month`, `year`.
  - **Wait ticks** action: pauses the actions below it (20 ticks = 1 second).
  - **Only run if** on any action (the `if` button): that action runs only when its own conditions hold, with the
    same groups. The rest of the rule still runs.
  - **Dry run** lists, test by test, how a rule treats a sample event without running anything; **Test fire** runs the
    rules as they are on screen without saving; **Copy** duplicates a rule; **Template** adds a ready-made rule.
  - New player fields `blockBelow`, `blockAtFeet` and `lookingAtBlock`.
- **User variables**: named values saved in `m0-dev-tools-variables.json` and shared by rules, macros, scripts and the HUD.
  Read one with `{var.name}` (or `{var.name:fallback}`); set it with `/var set|add|toggle|remove|list|clear`, the new
  **Set variable** action (`value`, `+=1`, `-=1`, `toggle`, `delete`) or `m0.vars`. Changing one posts a **Variable
  changed** event.
- **Placeholder functions**: `{round(player.x,1)}`, `{calc(hp/max_hp*100)}`, `{if(hp<10,LOW,ok)}`, `{pad(var.n,3,0)}`,
  `{time(HH:mm:ss)}`, `{pick(a,b,c)}`, `{join(-,a,b)}`, `floor`, `ceil`, `abs`, `min`, `max`, `len`, `substr`,
  `replace`, `default`. An argument that names a placeholder is replaced by its value.
- **Item component placeholders**: `{hand.enchants}`, `{hand.lore}`, `{armor.helmet.rarity}`, `{offhand.trim}`,
  `{hotbar.3.enchant:efficiency}` and more, for the slots `hand`, `offhand`, `armor.helmet|chestplate|leggings|boots`,
  `hotbar.1-9` and `slot.0-40`. Properties: `enchants` (`.nl`, `.count`), `enchant:<id>` (level), `enchanted`,
  `stored_enchants`, `lore` (`.nl`, `.count`, `lore:<n>`), `name` (custom name), `rarity`, `unbreakable`, `repair_cost`,
  `durability_percent`, `custom_model_data`, `dyed_color`, `trim`, `potion`, `components`, `has:<component>`,
  `component:<id>` (the raw value of any component) and `tooltip` (`.nl`).
- **Custom placeholders**: `/var define <name> <template>` makes `{name}` expand to the template (placeholders and
  functions allowed); `/var defined` and `/var undefine` manage them.
- **Placeholders tab**: each row shows the token's live value in green, and the docs list variables, functions and your
  own placeholders.
- **Custom...** button on the Placeholders tab opens a manager for your own placeholders and saved variables: a list,
  an editor with `{` suggestions and a live preview, Save (rename included) and a two-click Delete.
- **Script API additions**: `m0.on(event, fn)` hooks (chat, tick, move, join, leave, death, health, food, level, key,
  item_gained, item_lost, entity_nearby, variable_changed, ...), `m0.every(ticks, fn)`, `m0.after(ticks, fn)`,
  `m0.cancel(id)` and `m0.clearHooks()`; `m0.modules` (enable, disable, toggle, isEnabled, list); `m0.inventory`
  (count, find, held, select, selectItem, slots); `m0.blockAt`, `m0.lookingAt`, `m0.nearbyEntities`; `m0.vars`;
  `m0.fs` (small files in `config/m0-dev-tools/script-data`); `m0.http` (get and post, `// @async on` scripts only);
  `m0.getClipboard` and `m0.setClipboard`. Hooks keep running after the script ends: `/runscript hooks` lists them and
  `/runscript hooks clear` stops them.
- **Script error history**: `/runscript errors` lists the last failures with the script and line number, and failures
  also appear in the editor's Console. A hook that fails 5 times in a row is removed.
- **More automation triggers**: **Item gained** and **Item lost** (inventory changes), **Entity nearby** (an entity comes
  within 32 blocks), **Key pressed** (while no screen is open) and **Variable changed**.
- **More automation actions**: **Set variable**, **Play sound**, **Show title**, **Run rule** (another rule's actions;
  chains stop after three levels), **Webhook** (Discord or any JSON endpoint, https only, 30 per minute) and **Log to
  file** (`config/m0-dev-tools/automation-logs`).
- **Run history**: the editor's **History** button lists the last 50 runs of a rule with time, result, event and
  duration. Rules in the list can be **reordered by dragging**.
- **Script editor**: **Placeholders** is its own tab (type to filter, live values in green, click to copy a `{token}`,
  Shift+click to insert it). **Docs** now cover the whole `m0` API (hooks, variables, modules, inventory, world, files,
  web, debugging, scripts in automation), and the snippet palette (Ctrl+J) has hooks, timers, saved counters, modules,
  inventory, files, HTTP and error handling for Groovy, Kotlin and JavaScript. `m0.definePlaceholder(name, template)`
  and `m0.removePlaceholder(name)` create your own placeholders from a script.
- **Starter scripts**: nine new ones (chat reactor, timers, hotbar helper, look and scan, data and web, placeholder
  tricks, module switcher, debugging tour, diamond counter). Existing installs get them too; scripts you deleted stay
  deleted. The repository's `example_scripts` folder has every example in Groovy, Kotlin and JavaScript, with a table of
  which feature each covers, and a test checks that the Groovy and JavaScript ones parse.
- **Update checker** (Modrinth): tells you in chat when a newer release of the mod exists for your loader and
  Minecraft version. It asks once per session, in the background, the first time you join a world.
- **Canvas images** are found in `config/m0-dev-tools/images` and `config/images`, and `.gif` and `.jpg` load as well
  as `.png`. GIFs animate (per-frame delays, up to 200 frames).
- **Starter script** `replace-grass-below-with-stone.groovy` (world scripts).
- **`./gradlew runDebugMap`** starts the debug map in both loaders; `-Ploader=fabric` or `-Ploader=neoforge` starts
  just one.

### Changed
- The workbench sidebar is only as wide as its longest label needs ("Placeholders") plus padding, so the pages get
  more room.
- Automation rules run scripts with the same variables as everywhere else (`server` and `options` were missing).
- Tick interval and Player move rules are no longer held back by the loop guard (5 runs per 1.5 s) or the global rate
  limit (25 per 5 s): they run every tick when asked to. Tick-rule cooldowns count game ticks, not milliseconds. Tick
  events are only built while a rule listens for them.
- The rule editor's sidebar has the collapse button and the scroll bar again, like the other workbench pages.
- Failed image lookups are retried every 3 seconds, so a file added while the game runs shows up.

### Fixed
- On the Keyboard tab, keys no longer light up or show their tooltip through the floating key editor.
- The rule editor fits narrow windows: group headers move their buttons to a second row, filter, condition and action
  rows split in two, the settings boxes wrap, and long labels and hints are cut or wrapped instead of running off the
  pane.
- A `"` or other invalid path character in an image name crashed the Canvas; it now shows "not found".
- The script editor could not be typed into and a new script could not be renamed. Text input is now switched on,
  and rename works on the open tab (an unsaved script is only renamed in the tab).
- A rule with a short cooldown ran every other tick because the cooldown was measured in wall-clock milliseconds.

## 2.4.0-BETA - `j25-mc26.3-2.4.0-BETA` (2026-12-02)

### New
- **Autopilot tab** in the workbench sidebar, with **Baritone** support and an **action recorder**.
  - **Baritone** is bundled inside the mod on Fabric and NeoForge (a newer installed Baritone is used instead). The tab
    can walk to coordinates or your tracked waypoint, mine a block, follow, farm, explore, pause, cancel and run any
    Baritone command, with switches for Break, Place, Sprint, Parkour, Items, Drops (allow drops of 8 blocks instead of
    3) and Debug (Baritone says in chat why it found no path). `thisway`, `forward` and `goal` also start pathing, and
    Parkour includes parkour-ascend. Go there with only x z reaches that column at any height; give y for an exact spot.
    `runClient` and `runDebugMap` start with Baritone installed.
  - **Action recorder** records movement, looking, attack, use, the hotbar slot, the inventory and clicks in chests and
    other menus every tick, saves it in `config/m0-dev-tools-recordings`, and replays it, once or in a loop. A replay
    waits for a chest to open and stops if you open a menu the recording did not have.
  - **Walk to start**: Baritone walks to the recorded start (drops of 8 allowed), then the recorder walks the last
    stretch onto the exact position and facing and waits until you stand still. Without Baritone it does this for
    starts up to 8 blocks away. It says why when it cannot (another dimension, no path).
  - **Drift correction**: positions are recorded too. If a replay drifts off the path (falling off a jump at a
    different spot), it pauses, backs up to the last moment you stood still, walks back there and carries on, up to 6
    times. Recordings made without positions replay without this.
  - Both are in the Click GUI (Navigation), with unbound keys for recording, replaying and cancelling Baritone.
    Placeholders: `{baritone.status}`, `{recorder.state}`, `{recorder.frames}`.
- **Fast Join** (Technical): joining a world no longer waits on the "Loading terrain" screen. You are let in at once
  and held in place, as if paused, until the ground around you is ready (at most 20 seconds). Portals keep their
  screens, and the singleplayer server still prepares its spawn area first.
- **Collapsible sidebar** in the workbench: the chevron at the bottom folds it to an icon rail. When the window is
  too short for every tab the list scrolls (wheel, or click its bar), and the chevron never covers a tab.
- **Floating key editor** on the Keyboard tab: the keyboard uses the full width and the macro editor opens over it
  (on the side away from the key you clicked), with a close button. The Game toggle moved to the toolbar.
- **Command builder** replaces typing commands separated by `;`: one command per row with add, remove, reorder,
  placeholder suggestions (type `{`, Tab completes), colouring and a preview of what it resolves to.
- **Placeholders in chat**: known `{placeholders}` are coloured while typing, suggested after `{`, previewed with
  the resolved text, and expanded when the message or command is sent. Unknown braces are left alone.
- **Builder steps**: besides commands, the command builder has Wait (ticks) and If (condition, then, else) steps.
  Macros understand `wait:<ticks>` and `if:` conditions with `<`, `>`, `<=`, `>=`, `contains`, `&&` and `||`.
- **Waypoints tab**: columns for name, coordinates, distance and category, with each waypoint's colour. The
  Category button opens a list to assign one, and the new Color button picks a colour (or Automatic).
- Keyboard keys are drawn as rounded, solid caps in their category colour.
- **Graph types**: the Graph element can be a line, smooth curve, steps, bars or dots.
- **NBT inspector**: container items show as `#slot count x item`, compounds and lists are summarised (it used to
  print `Optional.empty`), and the canvas settings choose which parts it shows.
- **Cave Finder** (new module, same server opt-in as X-Ray; also in the X-Ray tab): outlines the caves around you
  through the walls. It does not search for cave air, because only carver caves are made of it and most big caves
  are plain air. A 4x4x4 cell counts as cave when enough of it is air below the surface of its column; touching cells
  form one cave, small pockets are dropped, and only the outside of each cave is drawn, fading with distance, with
  an optional line to the nearest one. No block is hidden. Placeholders: `{cave.count}`, `{cave.nearest.distance}`,
  `{cave.nearest.dir}`, `{cave.nearest.xyz}`.
  Scanning runs on a background thread, the surface is found from the chunk itself, leaves are not a roof, and it
  does nothing in the Nether.
- **Minimap**: smooth round frame with a bevel, compass plates on the frame, waypoint badges with their first
  letter (the followed one shows its distance), a larger player arrow, rounded entity dots and a plate behind the
  info lines.
- **Macro Keybinds**: when a macro has several runs waiting, the line shows "2x waiting 2.0s" and each run is
  listed under it ("1. starts in 2.0s"); an option switches that to counting only. New token `{runs}`.
- **Add element** is three columns again, with descriptions.
- **Starter scripts**: three Groovy and three JavaScript examples are written to the scripts folder the first time,
  with comments on what each part does.
- **More placeholders**: `{player.speed}`, `{player.armor}`, `{player.air}`, `{player.fall_distance}`, `{player.ping}`,
  `{player.effects}`, `{player.xp.progress}`, `{world.weather}`, `{world.moon_phase}`, `{world.day}`, `{module.<id>}`,
  `{xray.*}`, `{minimap.*}`, `{radar.*}`, `{macro.count}`, `{macro.pending}`, `{waypoint.*}`, `{schematic.*}`.
- **X-Ray tab** in the workbench sidebar (the `[` key opens it): block list with icons and colour swatches, range, the
  on/off switch, and per-block colour (swatches or hex). The old X-Ray screen is gone.
- **Macro Keybinds**: `{wait}` shows only the time ("1.5s"), and the Macros tab has an Overlap switch; off ignores the
  key while an earlier run of that macro still waits.
- **Canvas is the one place for HUD elements.** The "unified" elements are gone: Secondary Chat, NBT Inspector,
  Pick-up Notifier and Minimap are now picked in Add element like any other, and removing one from the canvas
  switches it off in game. Switching the module on in the module list puts it back on the canvas. A module that is
  switched off still shows on the canvas as switched off.
- **Macro Keybinds** is now one canvas element, with pending macros shown on its lines instead of a separate Pending
  Macros HUD (removed). The line format is custom: `{name}`, `{id}`, `{key}`, `{delay}`, `{pending}`, `{commands}`,
  with presets, order, key and pending colours. `{pending}` shows how long a macro still waits (its delay or a wait step).
- **Dimming for every canvas element**: Opacity, and the screens where it shows fully (chat, inventory and containers,
  any screen). Items and pictures inside an element are not dimmed. Secondary Chat's "full opacity while chat is open"
  moved here (it keeps its message fade).
- Renamed: NBT Info HUD Overlay is NBT Info HUD, and Macro HUD is Canvas HUD.
- **Compass** canvas element: a heading strip with the eight points, ticks, a centre mark and the heading in degrees.
- **Macro Keybinds settings** in the canvas: line format (Name - [Key], [Key] Name, Key: Name, name or key only), order,
  key colour, hide unbound macros, show delay, title text and text shadow.
- Secondary Chat: the scrollbar can be dragged, and the border, tabs, scrollbar and buttons fade with the rest.
- **More HUD canvas elements**: radial gauge, sparkline graph (samples kept, interval, fill), crosshair (7 styles),
  group box (box, panel, header, divider), and image (a resource id, or `file:name.png` from
  `config/m0-dev-tools/images`). Elements can be put in a group.
- **More shapes**: pill, ellipse, ring, polygon, star, arrow, chevron, heart and more line directions, with corner
  radius, points, rotation and gradient (top to bottom or left to right).
- **Visibility and animation rules** for HUD elements: short conditions such as
  `{client.fps} < 30 && {hand.id} contains pickaxe` (`==`, `!=`, `<`, `<=`, `>`, `>=`, `contains`, `!contains`,
  `&&`, `||`), and a Screen rule that can match the screen name by contains, equals and so on.
- **Style templates**: save the look of an element and apply it to others (colours, box, text and spacing; position,
  size and content stay).
- **Nearby entity placeholders** accept `.hostile`, `.passive`, `.items` and `.type=<id>`, with new examples in the
  placeholder list.

- **WorldEdit expansion** (needs the mod on the server, which singleplayer has):
  - Weighted patterns (`50%stone,30%dirt,gravel`) and masks (`!m`, `>m`, `<m`, `%25`, `a,b`, `a&b`, `#existing`,
    `#solid`) work in `//set`, `//replace`, `//walls`, `//cyl`, `//sphere` and the rest.
  - New commands: `//pyramid`, `//hpyramid`, `//line`, `//curve`, `//generate` and `//deform` (expressions, also
    `//calc`), `//revolve`, `//hollow`, `//center`, `//forestgen`, `//flora`, `//overlay`, `//naturalize`, `//smooth`,
    `//drain`, `//fixwater`, `//fixlava`, `//snow`, `//thaw`, `//green`, `//removeabove`, `//removebelow`,
    `//removenear`, `//replacenear`, `//fill`, `//fillr`, `//count`, `//distr`, `//cut`, `//chunk`, `//butcher`,
    `//remove`, `//gmask`, `//limit`, `//help`, and `/ascend`, `/descend`, `/ceil`, `/thru`, `/jumpto`, `/up`,
    `/unstuck`, `//up`.
  - **Brushes** on any item (`/brush sphere|cylinder|clipboard|smooth|gravity|surface|paint|flatten|extinguish`,
    `/mask`, `/material`, `/size`, `/range`, `/none`) and **tools** (`/tool tree|deltree|repl|flood|info|lrbuild|farwand|navwand`).
  - **Symmetry** (`/sym x|y|z|radial <n>|off`): mirrors or radially copies every edit and brush stroke.
  - **Gizmo**: an Axiom-style transform handle that is always shown on the clipboard (turn "Always show gizmo" off in
    the WorldEdit settings to raise it with `/gizmo` instead). Hold left-click on an axis arrow and drag to move,
    drag a ring to rotate around X, Y or Z by any angle (the ghost turns as you drag; the step is the "Gizmo
    rotation snap" setting, Shift gives 1 degree), drag the centre to place it on the block you look at and
    right-click the centre to paste. What is under the crosshair is drawn bold and named in the action bar, and the
    handles stay grabbable from far away. Also `/gizmo move|rotate [x|y|z] <deg>|reset|snap|flip|here|aim|apply|cancel`.
  - **Resize the selection by its faces**: look at a face of the selection box, hold the middle mouse button and drag
    out to grow it or in to shrink it.

- **Profiler** (Utilities > Profiler, `/m0profiler`, a bindable key): a live overlay and a tab in the Canvas sidebar (the key, `/m0profiler` and the Click GUI row open it) showing which
  entity types, block entity types, chunks and single entities take the tick, with per-tick milliseconds, how often
  they ran and the worst tick (the same idea as Spark and Observable). On the server it times
  `ServerLevel.tickNonPassenger`, every block entity ticker and every dimension's tick, so a hopper line or one mob
  farm chunk shows up by name and position. Start and Stop, and the last results stay until you start again. Click a chunk or single entity row to copy a `/tp` to it. Source can be
  the server (needs the mod there and operator rights; singleplayer has both) or the client's own entity ticking.
  `/profiler start [seconds]`, `/profiler stop` and `/profiler report [seconds]` run a timed profile from chat or the
  console and print the result; `/m0profiler export` saves it as text. Timing is off whenever nobody is looking, so it
  costs nothing then.
- **Schematic material list and tracker**: the list now counts what is inside containers (chests, barrels, shulker
  boxes, even boxes inside boxes) and what entities hold (item frames, armor stands, minecart and boat chests),
  breaks everything down into **raw materials** through the crafting recipes (planks into logs; singleplayer, as only
  the integrated server knows the recipes), and shows what is **missing** after what is already built and what you
  carry. Rows can be edited: give an item a fixed amount, leave it out, or restore it (saved next to the schematic as
  `<name>.materials.json`). `//litematic materials [missing|raw [missing]]`, and `//litematic tracker` shows a small
  HUD panel with progress, the next unfinished layer and the missing items.
- **Schematic verifier** (`//litematic verify`, `verify live`, `verify report`, or Check build in the schematic tools):
  compares the world with the placed schematic, a few thousand blocks per tick, and reports the share built, what is
  missing, wrong block, wrong state or extra, per layer, per block type and block by block. Click an error to copy a
  `/tp` to it. Entities in schematics (item frames, armor stands, minecarts, boats) are now saved and read in
  `.litematic` files, for counting; pasting still does not spawn them.
- **Schematic editing** (`//litematic tools`, the Tools button in the workbench tab, or the commands):
  - **Palette replace**: `//litematic swap <block> <block>` swaps every state of one block for the same state of
    another (stairs keep their facing and half).
  - **Block equivalence**: `//litematic equiv add <a> <b> [<c> <d>]`, `equiv remove`, `equiv ignore <property>`,
    `equiv list|clear`: blocks that count as the same when the build is checked and outlined (cobblestone for stone),
    and block state properties that are never compared. Kept in `schematics/equivalence.txt`.
  - **Vertical rotation**: `//litematic tilt x|z [quarter turns]` turns the build on its side. Blocks that can face up
    and down turn with it; stairs, doors and signs keep their state.
  - **Layer-limited paste**: `//litematic paste layer`, `paste layers <from> <to> [air]`, and a paste with one layer
    shown only builds that layer.
  - **Undo and redo** (`//litematic undo`, `redo`, and buttons) for swaps, tilts and pastes, in the order they were
    done; undoing a paste reverts your latest WorldEdit edit on the server.
- **Loot table viewer and roll simulator** (Utilities > Loot Viewer, `/m0loot`): look at a block, a chest, a container
  minecart or a mob and press the button (or `/m0loot look`, or name a table with `/m0loot table <id>`, find ids with
  `/m0loot list <text>`). It shows every pool and entry with its chance, count range and conditions, and rolls the
  real table thousands of times with your luck, held item (Fortune, Looting, Silk Touch) and "killed by a player",
  with the average per roll, the chance of getting an item at all and the best and worst roll next to what the
  structure predicts. Unopened structure chests show what they will hold. Needs the mod on the server and operator
  rights; singleplayer has both.
- **World border on the map**: the world map tints everything outside the border and draws its edge (orange while it
  moves); the minimap tints what lies outside it. Overlays > Map > World border.
- **Waypoint categories**: waypoints can be put in General, Home, Farm, Mine, Portal, Shop, Danger or any name you make
  up (right-click a waypoint on the map to cycle, or `/waypoint category set <id> <name>`). Each category can be shown or
  hidden on the world map, the minimap and in the world (Overlays > Waypoints, or `/waypoint category show|hide`).
- **Death points can expire**: Overlays > Waypoints > "Remove after" (never, 10 min ... 1 day). They still go when you
  get back to them.
- **Fast Quit**: leaving a singleplayer world takes you to the title screen at once while it keeps saving in the
  background; a toast with the elapsed time and a moving bar stays up, title screen included, until it says "World saved". Reopening that world, or closing the game, waits for the save. The
  world list shows a world that is still saving as normal. Inspired by the FastQuit mod (MIT); written from scratch.
- **Extra keybinds and conflicts**: `/keybind extra add <action> <key>` makes any number of further keys or mouse
  buttons trigger an action (the Controls screen is unchanged); `/keybind conflicts` lists keys that do several things
  with a button to free each one. In the Keyboard tab of the workbench every key now shows a tooltip on hover (game
  binds, extra keys, macros), keys with conflicts have a red corner and a legend entry, and the game binds of the
  selected key have an x to unbind them or remove the extra key.
- **Keep Chunks** (off by default): the client keeps chunks the server stopped sending, within a radius of up to 64
  chunks, and draws as far as your own render distance even when the server's is smaller. Chunks out there show what the
  server last sent. Takes effect when you next join or change dimension.
- **Chunk pregeneration** (singleplayer / LAN host): `/pregen start <radius> [x z]` generates a square of chunks from the
  middle outwards a little each tick, with progress on the action bar, `/pregen pause|resume|cancel|status`.
- **World downloader** (also in the ClickHUD under Technical): `/worlddl start [name]` writes every chunk a multiplayer server sends into a new save in
  `saves/` (blocks, signs, banners, spawners and other block entities, lighting). `/worlddl save` writes what is
  loaded, `/worlddl stop` finishes and writes `level.dat`. No entities, no chest contents; unvisited terrain is
  generated fresh. Use it where the server allows it.
- **Container preview**: look at a chest, barrel, shulker box or other container you have opened before and the items
  it held are shown with the time you last saw it. Chest Finder settings choose where it appears (next to the crosshair
  or any corner), the style (icons and names, icon grid, text only), the time format (5 min ago, date, both, none), the
  number of rows, the opacity and whether it needs sneaking.
- **Waypoints tab** (workbench sidebar, also `/waypoint gui` and the waypoint key): every waypoint of the world with
  search, a category filter, and buttons for Track, Teleport, Rename, Category, Copy xyz and Delete (a second click
  confirms). Categories are managed on the left: add your own (they exist with no waypoint in them), rename, delete
  (its waypoints go back to General), and show or hide each one on the maps and in the world. This replaces the old
  waypoint screen.
- **Entity Radar, Command History and Message History** now live only in the workbench tabs; the R, `;` and `'` keys
  open those tabs. Radar has a search by name, a filter (Hostile, Neutral, Passive, Players, Other) and click-to-teleport
  (it moves the freecam camera while freecam is on). Both histories have a search.
- **Typing a number**: Ctrl+click or middle-click a number setting (Render Distance, Printer Blocks per Tick, ...) to
  type its value; Enter or Escape closes the box.
- **Keyboard tab**: keys are coloured by the category of the game action on them, with a pip per binding, the legend
  chips filter the keys (Macro, each category, Conflict), a search box highlights the keys of an action, the tooltip
  shows each action's category, and **Bind...** adds a game action to the selected key from a searchable list.

### Fixed
- **X-Ray** no longer redraws every highlight while you move. Chunks are scanned over their full height once, instead of
  being rescanned whenever you crossed a 16-block step in height or changed the range.
- **Script editor** no longer reports "Unclosed string literal" for an apostrophe in a comment (comments and
  triple-quoted strings are skipped).
- The **ID** and **Name** labels in the Macros tab no longer overlap, and the sidebar tooltip no longer stays on screen
  after clicking a tab.
- **Macro Keybinds** line colours (`<#rrggbb>` and `&r`) were not applied in game.
- **Secondary Chat** hover no longer works through other screens such as the canvas.
- **Canvas menu tooltip** stayed on screen after clicking the menu button (a clicked button kept keyboard focus).
- **Macro Keybind HUD** showed on the canvas and in the HUD even when switched off; every switch for it now means the
  same thing.
- **Script editor layout**: the buttons overlapped the list and ran past the pane; they are now a grid across the pane
  and the status bar no longer runs into its key hints.
- **Map overlay panel**: the scrollbar can be dragged (also in lists such as Secondary Chat's), and small wheel steps
  move a visible amount. A secondary chat window no longer takes clicks meant for the map panel, the Quit button of the
  pause menu or any other button behind it (**Remove after** for death points was one of those clicks).
- **Structure search on the map** runs on its own threads, drops the work for a view you zoomed away from, and no
  longer recalculates the whole view every frame, so the map stays responsive.

### Changed
- **ClickHUD categories** are now task-based: Building, World Overlays, Vision, Navigation, Inventory & Items,
  Movement, Gameplay, Technical, HUD, Chat & UI. Dynamic FPS and Quick Teleportation are listed too.
- The HUD editor was reworked: new toolbar icons (save, exit, check, arrows, plus, menu), margin and label options, and
  a slimmer inspector that only shows what the chosen element uses.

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
