# Ideas from other mods

Looked at on 2026-12-01, using the Minecraft 26.3 builds from Modrinth.

## What was looked at

| Mod | License | How |
|---|---|---|
| Pick Up Notifier 26.3.0 | MPL-2.0 | decompiled |
| Carpet 26.3 | MIT | decompiled; rule, command and logger names |
| Tweakeroo 0.30.2 | LGPL-3.0 | decompiled; feature and option names |
| Eclipse's Tweakeroo Additions 0.7.7 | LGPL-3.0 | option names |
| Axiom 6.1.5 | All Rights Reserved, EULA | **not decompiled**; only its interface strings and Modrinth page |

Axiom's EULA page could not be read (it needs a browser), so its code was left alone. Anything taken from Axiom below
is a feature idea to design from scratch. Check the EULA before going further than that. No code was copied from any of
these mods. This was a survey of feature lists, not a review of how each feature is implemented.

Effort: **S** up to a day, **M** a few days, **L** more than a week. "Opt-in" means it needs the server opt-in that
Reach and Instant Break use.

## Suggested next

| # | Feature | From | Effort | Why it fits, and how to do it better |
|---|---|---|---|---|
| 1 | Hand restock and tool switch (best tool, swap before it breaks) | Tweakeroo, Eclipse | S–M | Missing here and used constantly. One "Inventory Helper" module with a shared item-fetching routine (the printer already has one). |
| 2 | Warnings: low durability, expiring effects, low health, hunger or air | Tweakeroo, Eclipse | S | Offer them as automation events and a HUD element, so each warning can be styled and can run a macro. |
| 3 | WorldEdit `//copy`, `//paste`, `//rotate`, `//flip` with a ghost preview | Axiom, WorldEdit | M | `//copy` can produce a schematic in memory; preview, transform, paste and undo already exist. |
| 4 | Selection nudging by scroll, and clone, move and stack with a live preview | Axiom | M | Same preview as above, driven by the existing wand selection. |
| 5 | Shape and brush tools: sphere, cylinder, smooth, flatten, replace brush | Axiom | M each | Sphere and cylinder commands exist; add held-item brushes on top of the incremental, undoable edit task. |
| 6 | Block masks for edits (only solid, only given blocks) | Axiom | M | Applies to every existing edit command at once. |
| 7 | Container and map preview when looking at a block or hovering an item | Tweakeroo | M | The block data request and the shulker tooltip already exist. |
| 8 | Hopper counters per wool colour | Carpet | M | Server side. Show them in Farm Rate Meter and on the HUD instead of chat only. |
| 9 | Fake players (`/player`) for keeping farms loaded and testing | Carpet | L | Valuable but intricate on the server; operators only. |
| 10 | Persistent placements, several at once, and a placement list | Litematica-style | M | The biggest gap in our schematics. |

## Smaller candidates

| Feature | From | Effort | Notes |
|---|---|---|---|
| More disable toggles: boss bar, scoreboard, portal screen closing, fire and freeze overlay, nausea, dead mobs, block entity rendering, particles | Tweakeroo | S each | Extend the Tweaks module and its settings page. |
| Periodic attack and use (AFK clicking) | Tweakeroo | S | Could be an automation action instead of a new module. Opt-in. |
| Breaking restriction (line, plane, layer) | Tweakeroo | S | Reuse Placement Restriction's modes. Opt-in. |
| Fly speed presets, no-clip for creative | Tweakeroo, Axiom | S–M | Creative only. |
| Copy sign text, tab-complete looked-at coordinates, death coordinates in chat | Tweakeroo | S | Death waypoints already exist. |
| Auto reconnect | Eclipse | S | Keep off by default; some servers forbid it. |
| Player join, leave and game mode notifications | Eclipse | S | Fits chat highlights or automation events. |
| TPS, mob caps and packet HUD loggers (`/log`) | Carpet | M | Expose as HUD placeholders so they work on the canvas. |
| Rules: movable block entities, shulker box stacking, optimised TNT, push limit | Carpet | M–L | These change game behaviour. Only worth it as a clearly separate server feature; running Carpet beside this mod is the cheaper choice. |
| Angel block in survival worlds, replace mode, no-update placement | Axiom | M | Server side, operators only. |
| Biome painter, noise and gradient painting, path tool, text tool | Axiom | L | Needs an editor interface; do after masks and brushes. |

## Already covered

Zoom, freecam, freelook, fullbright, reach, fast placement, placement restriction, angel block, permanent sneak and
sprint, many render disable toggles, shulker preview, tick controls, light and chunk overlays, slime chunks, structure
boxes, ruler, `//materials`.

## Done since

- WorldEdit `//copy`, `//paste`, `//rotate`, `//flip` with a ghost preview (suggestion 3).
- Most of the disable toggles, and creative no-clip.
- TPS, MSPT, mob caps and packet rates, as placeholders instead of a `/log` command.

## Done in this round

- Schematic easy place and printer, and `.schem` files.
- Pickup feed, informed by Pick Up Notifier: real pickup detection from the server's pickup message instead of
  comparing inventories, arrows and experience, combining, hidden items, creative-mode hiding, four styles and
  animations. Still different there: it has a tooltip-style background and a settable maximum screen height; ours is
  sized and placed on the HUD canvas.
