# Source layout

The shared code is split into three Gradle projects. Each loader project (`fabric`, `neoforge`) compiles the sources
of all three into its own jar, so nothing built in these projects is distributed.

| Layer | Project | Depends on | Holds |
|---|---|---|---|
| 1. Logic | `core` | no Minecraft (gson, log4j, annotations, script engines only) | config, scripting, automation, macros data, schematics, WorldEdit math, formats, the ports `Platform`/`Services`/`Event` |
| 2. Adapter seam | `platform` | `core`, Minecraft types | loader-neutral events, commands, networking and client services (`me.m0dii.platform.*`); each loader implements them |
| 3. Game-bound | `common` | `core`, `platform`, Minecraft | modules, screens, rendering, mixins, resources |

Packages are the same in every layer (`me.m0dii.modules.automation` has files in `core` and in `common`), so moving
a class between layers needs no import changes.

## Rules

- `core` has no Minecraft on its classpath: an `import net.minecraft...` there does not compile. Its tests
  (`./gradlew :core:test`) run without the game.
- `platform` never imports `common`.
- A class that needs the game for one small thing is split: the logic goes to `core`, the game call stays in `common`
  and reaches the logic through a hook. `ModuleBase` (core) / `Module` (common) is the example: `Module` overrides
  `canEnable()`, `showStatus()`, `keyLabel()` and `onToggled()`.
- Other splits of the same kind: `HudShapeInfo` (core) / `HudShapes` (drawing), `HudDim` (core, asks a hook which screen
  is open; `M0DevToolsClient.init` supplies it), `KotlinAddon` (core) / `KotlinAddonPrompt` (chat message),
  `ScriptTypes` / `ScriptEnvironment` (what a script can reach), `LegacyKeyCodes` (plain numbers; its test in `common`
  checks them against the game's key constants).
- Shared pieces go in the lowest layer they fit: `ModInfo` (mod id, logger), `NumberText`, `HudCanvasLayout`,
  `StringUtils.appendWrapped` in `core`; `ServerAccess`, `CommandSuggestions` in `common`.

## Checks

- `./gradlew :core:test :common:test` - unit tests (core's need no game).
- `./gradlew :fabric:runSelfTest :neoforge:runSelfTest :fabric:runServerSelfTest :fabric:runProductionSelfTest` - the in-game
  self test with screenshots (the last one runs from the built jars, which proves all three layers are packaged).
- `./gradlew :fabric:runDebugMap -Pm0dev.debugmap.exit` - station tour with HUD screenshots.
- `./gradlew :core:runPackIde` - the datapack editor on its own, without Minecraft, on the showcase packs (written to
  `core/build/packide-dev`, edits are kept). `-Pshot=out.png` writes a picture of the window and exits, `-Popen=<file in the
  pack>[,<file>]` and `-Pbottom=<tab>` choose what is shown. There is no world behind it, so command checking, registries and
  scores answer with nothing; it is for working on the look.
