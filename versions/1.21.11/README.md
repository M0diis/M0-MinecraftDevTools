# Minecraft 1.21.11 build

The 1.21.11 jars (Fabric and NeoForge) are built from the same sources as 26.3. Nothing in this folder is a copy of
the game code, except the few files that cannot be written as a rewrite rule.

```
versions/1.21.11/
  rules.txt             rewrites applied to every source file (renames, small API differences, dropped mixins)
  rules-neoforge.txt    rewrites for the NeoForge jar only (applied after rules.txt)
  accesswidener.extra   access widener lines only 1.21.11 needs (Fabric), added to fabric/src/main/resources/m0dev.accesswidener
  accesstransformer.extra   the same for NeoForge
  overlay/              files that replace or add to the generated sources, for both loaders
  overlay-fabric/       the same, Fabric only
  overlay-neoforge/     the same, NeoForge only
  fabric/ neoforge/     the Gradle projects (build.gradle.kts), plus build/ with the generated sources
```

## How the build works

`./gradlew :fabric-1.21.11:build` (or `:neoforge-1.21.11:build`) runs `generateSources` first
(`buildSrc/.../VersionTransform.kt`):

1. `core`, `platform`, `common` and the loader's own sources are merged into `<loader>/build/generated/java`.
2. The rules are applied to them (and to resources such as the mixin configs and the mod metadata).
3. The overlay folders are copied over the result.

Then the loader plugin compiles against 1.21.11. Fabric uses Loom with Mojang mappings and remaps the jar to
intermediary names (the mixin annotation processor writes the refmap); NeoForge runs on the Mojang names directly.

Never edit `build/generated`; change the 26.3 source (when the code is not version specific), a rule, or an overlay file.

Useful commands:

```
./gradlew :fabric-1.21.11:compileJava -Pm0dev.allErrors     # every compile error, not only the first 100
python tools/version-probe/errfiles.py <log> -s             # the errors per file with their source line
python tools/version-probe/mixincheck.py <generated java> <game jar>   # mixin targets and handler signatures against the game
tools/version-probe/api.sh net.minecraft.client.gui.GuiGraphics drawString        # the 1.21.11 API of a class
./gradlew :fabric-1.21.11:runSelfTest :neoforge-1.21.11:runSelfTest                # the in-game self test
./gradlew :fabric-1.21.11:runProductionSelfTest                                    # the same from the remapped release jar
```

## Rules of thumb

- A difference that is a rename goes in `rules.txt` (`sub` for text, `call` for method calls with an extra argument,
  `nocall` to exempt a file, `delete` to drop a file).
- A difference in how something is done goes in an overlay file (keep it small), or into the 26.3 source when the code
  can be written so that it works on both (`LitematicCodec.NAME_KEYS` is an example).
- A mixin whose target does not exist is listed under `delete`; keep the list below up to date.
- Mixin targets that are lambdas have names that depend on the loader: `method_NNNNN` on Fabric (intermediary),
  `lambda$name$N` on NeoForge. `rules-neoforge.txt` has the second spelling.

## What differs in 1.21.11

Working, with a different implementation:

- World overlays (lines, boxes, floating text, schematic ghosts) are drawn immediately into the game's buffers
  (`overlay/java/me/m0dii/render`); 26.3 records them on the game thread and replays them on the render thread. Fabric
  fires them from `WorldRenderEvents.AFTER_ENTITIES`, NeoForge from `RenderLevelStageEvent.AfterEntities`.
- Key codes are GLFW codes (`InputConstants.KEY_*` already follow the version; `KeyCompat` covers `isKeyDown`).
- FastQuit waits for the world to save by running `Minecraft.runTick`.
- Field of view (zoom, freecam) and rain effects are injected into `GameRenderer.getFov` and
  `WeatherEffectRenderer.tickRainParticles` (`overlay/java/me/m0dii/mixin`); the hand tweak into `ItemInHandRenderer`.
- The map reads block textures from `BlockModelShaper`; fluids use their particle texture.
- `/tree` and the other generators use configured features.
- Chat routing, held light, freecam's player model, the HUD tweaks (text and item scaling), the edit box theme, the
  no-clip view and the map mob icons keep their 26.3 mixins with the class and method names of 1.21.11.

Not available in 1.21.11:

| Dropped | Effect |
|---|---|
| `MinecraftSdlAccessor` | none: FastQuit does not need the SDL event pump |
| `GuiRenderStateMixin` | HUD Tweaks does not correct the bounds of picture-in-picture elements (1.21.11 has no such method) |
| Kotlin add-on | not built for 1.21.11 yet |

## Limits of the Fabric build on 1.21.11

Fabric's 1.21.11 game is obfuscated, so at runtime its classes have intermediary names (`class_1657`, `method_6047`).
The Groovy and JavaScript script engines reach the game through those names, so scripts written with Mojang names
(`player.getMainHandItem()`, as in the example scripts and snippets) do not work there; they do in a development
environment and on NeoForge, which runs on Mojang names. Everything else works the same in both. The production
self test (`runProductionSelfTest`) therefore reports the script examples and snippets as failures, plus the checks that
read game fields by their Mojang name through reflection (`allMessages`, `startUseItem`, ...); these are limits of the
test and of scripting, not of the mod's own features.

NeoForge 21.11 ships MixinExtras 0.5.3, which fails to apply some injectors of this mod; the NeoForge jar nests
MixinExtras 0.5.5 (jar-in-jar), which wins.
