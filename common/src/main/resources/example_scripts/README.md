# Example Scripts

These sample scripts are grouped by use case. Each example is mirrored in Groovy (`.groovy`), Kotlin (`.kts`),
and JavaScript (`.js`). Open them from the Scripts tab of the script editor (`,`).

Available bindings in the script context:
- `client`, `source`, `player`, `world`, `options`
- `server` (the integrated server; `null` on a multiplayer server)
- `m0`, the helper described below. In an automation rule's Run script action there is also `event`.

## What the examples cover

| Feature | Example |
|---|---|
| Player facts, chat output | `utility/report-player-status` |
| Particles and client effects | `client-effects/particle-ring` |
| Items, giving a kit | `inventory/give-starter-kit` |
| `m0.inventory` (count, find, select, slots) | `inventory/hotbar-helper` |
| Placing and replacing blocks (server thread) | `world/place-diamond-block-below`, `world/replace-grass-below-with-stone` |
| `m0.blockAt`, `m0.lookingAt`, `m0.nearbyEntities` | `world/look-and-scan` |
| Event hooks `m0.on(...)` and saved variables `m0.vars` | `utility/diamond-counter`, `utility/chat-reactor` |
| Timers `m0.every`, `m0.after`, `m0.cancel` | `utility/timers` |
| `m0.modules` | `utility/module-switcher` |
| `m0.fs`, `m0.http` (async), clipboard | `utility/data-and-web` |
| Placeholder functions, custom placeholders, `{var.x}` | `utility/placeholder-tricks` |
| Errors, `/runscript errors`, `/runscript hooks`, try/catch | `utility/debugging-tour` |

Not shown in a file because it is one line: `// @async on` as the first line runs a script in the background
(needed for `m0.sleep` and `m0.http`); the snippet palette (Ctrl+J) has a template.

## Quick reference

- Output: `m0.print`, `m0.log`, `m0.message`, `m0.actionbar`, `m0.chat`, `m0.command`
- Placeholders and macros: `m0.placeholders("{player.x}")`, `m0.macro("id")`
- Hooks and timers: `m0.on(event, fn)`, `m0.every(ticks, fn)`, `m0.after(ticks, fn)`, `m0.cancel(id)`, `m0.clearHooks()`
- Data: `m0.vars`, `m0.fs`, `m0.http`, `m0.clipboard`, `m0.setClipboard(text)`
- Game: `m0.modules`, `m0.inventory`, `m0.blockAt`, `m0.lookingAt`, `m0.nearbyEntities`
- Flow: `m0.sleep(ms)` (async only), `m0.sync { }`, `m0.call { }`, `m0.checkCancelled()`
- Debugging: `/runscript errors`, `/runscript hooks`, `/runscript running`, `/runscript stop`
