# Supporting more Minecraft versions

Decision: support the newest release of each Minecraft line only (26.3, not 26.1 or 26.2; 1.21.11, not 1.21.1-1.21.10;
1.20.6; 1.19.4), instead of every patch version. The source layout (see `architecture.md`) is the preparation: `core`
has no Minecraft dependency, so a port changes `platform` and `common`.

Status: 26.3 and 1.21.11 (Fabric and NeoForge) are built. 1.20.6 and 1.19.4 are not started; the measurements below
are what the decision was based on. How the 1.21.11 build works, and what differs in it, is in
`versions/1.21.11/README.md`.

## How it was measured

`tools/version-probe` compiles a copy of `core` + `platform` + `common` against another Minecraft version with Mojang
mappings (Fabric Loom, compile only) and counts what no longer compiles:

```
tools/version-probe/probe.sh 1.21.11        # log: tools/version-probe/build/1.21.11.log
tools/version-probe/probe.sh 1.20.6 --raw   # --raw: do not apply renames.sed first
python tools/version-probe/perfile.py tools/version-probe/build/1.21.11.log   # errors per file
```

Two details matter when reading the numbers:

- javac stops after import errors by default and hides everything else; the probe passes
  `-XDshould-stop.ifError=FLOW` so method and type errors are counted too.
- `renames.sed` applies the one rename that is purely mechanical and would otherwise hide the rest
  (`GuiGraphicsExtractor` is `GuiGraphics`, `extractRenderState` is `render`, and so on).
  Without it, 1.21.11 reports 625 errors, 549 of them this single class.

These are compile errors only. Runtime behaviour (render order, mixin targets that still compile but no longer match,
packet formats, save formats) is not covered and comes on top.

## Results (measured 2026-12-04)

| Target | Java | Errors | Files with errors | Of which mixins | Verdict |
|---|---|---|---|---|---|
| 26.3 | 25 | 0 | 0 | 0 | current |
| 1.21.11 | 21 | 1,351 | 237 | 33 | doable, about 60 distinct API differences |
| 1.20.6 | 21 | 3,065 | 339 | 56 | large: whole subsystems are missing |
| 1.19.4 | 17 | 3,658+ (compile ran out of memory) | 366+ | 66+ | not worth it |

About 730 source files in total. `core` itself compiles unchanged at language level 21 (checked with
`--release 21`), which is what 1.20.6 and 1.21.11 need. At level 17 it does not (library calls and pattern matching
added after 17), so 1.19.4 would also need `core` changes.

### 1.21.11 (1,351 errors, 237 files)

Most errors are a few renames:

| Difference | Sites |
|---|---|
| `GuiGraphics.text(...)` is `drawString(...)` | about 520 |
| `mc.gui.screen()` / `mc.gui.setScreen(...)` are `mc.screen` / `mc.setScreen(...)` | about 160 |
| `sendSystemMessage` / `sendOverlayMessage` on the player | about 125 |
| `InputConstants.Type.KEYBOARD`, `InputConstants.isKeyDown` | about 120 |
| `mainCamera()`, `GuiGraphics.item(...)`, `rotate`, `x()/z()` accessors | about 130 |

The real work is:

- About 30 mixins and a few classes that do not exist there: `Hud`, `ContainerInput`, `ContextualBar`, `RenderPass`,
  `LightCoordsUtil`, the HUD-tweaks render states (`GuiRenderState` and friends), `WeatherRenderState`,
  `FirstPersonHandsAndItemsRenderer`, and the map's `BlockStateModelSet` / `BlockTintSource` / `BakedQuad`
  (`BlockStyles`, `ChunkScanner`, `SchematicRenderer`, `CustomRenderLayers`).
- Key codes: 26.x uses SDL scancodes, 1.21.11 uses GLFW. `LegacyKeyCodes` already converts GLFW to SDL for old
  configs; a 1.21.11 build needs the reverse mapping (and `GLFW_*` constants in place of the SDL ones).
- `fastquit/MinecraftSdlAccessor` has no counterpart (no SDL there).

### 1.20.6 (3,065 errors, 339 files)

On top of the 1.21.11 differences, these are missing or different in 1.20.6:

| Difference | Sites |
|---|---|
| `Identifier` is `ResourceLocation` | about 540 |
| input events `MouseButtonEvent` / `KeyEvent` / `CharacterEvent` (1.21.9+); older signatures are `(double, double, int)` and so on | about 130, plus 101 overrides that no longer match |
| `RenderPipelines` / `RenderTypes` (custom rendering, 1.21.6+) | about 90 |
| `DeltaTracker` | 43 |
| GUI matrix API (`pushMatrix` / `popMatrix` against `PoseStack`) | about 70 |
| newer NBT getters (`getIntOr`, `getStringOr`, `getCompoundOrEmpty`) | about 35 |
| `getMinY/getMaxY`, `getSelectedSlot`, `Input`, `SubmitNodeCollector`, `Villager` package, ... | rest |

This touches almost every screen and renderer.

### 1.19.4 (at least 3,658 errors, 366 files)

Additionally missing: `GuiGraphics` itself (the GUI drew through `PoseStack` and `GuiComponent`; 550 uses), the
custom payload system (`CustomPacketPayload`, `StreamCodec`, `RegistryFriendlyByteBuf`: the whole networking layer,
about 270 sites), data components, `WidgetSprites`, the chunk status package. It runs on Java 17, NeoForge does not
exist for it (Forge or Fabric only), and `core` needs downgrading. This is a rewrite of the UI and network layers.

## Recommendation

1. 26.3 and 1.21.11 first, from one source tree built by a version-switching tool (Stonecutter), with the version
   differences in `platform` and in `common`'s mixins and render code.
2. 1.20.6 afterwards, as a separate decision. Plan for about as much work again as 1.21.11, probably more.
3. Skip 1.19.4.

Suggested order for 1.21.11:

1. Multi-version build with Stonecutter (26.3 stays the default); Java 21 for the 1.21.11 jars.
2. A small version layer for the repeated differences (`GuiGraphics.text`, screen access, player messages, key
   constants) so call sites do not need `if` blocks. Where call sites change anyway, use the tool's version tokens.
3. Mixins: port or disable per feature; list from `perfile.py`.
4. Key-code mapping for GLFW.
5. Run the self tests (`runSelfTest`, `runServerSelfTest`, `runProductionSelfTest`) for the 1.21.11 jars.

## What is still unknown

- Runtime differences (see above). The only way to find them is to run the self tests on a port.
- 1.19.4 was measured only partly (memory); the number is a lower bound.
- Fabric API and NeoForge API differences in `fabric/` and `neoforge/` (about 20 files) were not probed; they are the
  loader implementations of the `platform` interfaces.

## 1.21.11: what it took (measured 2026-12-04)

The estimate above held: about 60 distinct API differences, handled by a rewrite layer instead of copies of the code.

| Part | Size |
|---|---|
| Rewrite rules (`versions/1.21.11/rules.txt`, `rules-neoforge.txt`) | about 250 rules |
| Overlay files (the overlay renderer, 4 mixins, 2 compat helpers, 2 loader event classes) | 10 files |
| Changes in the shared 26.3 code | 2 (block state keys in `LitematicCodec`, a self test case) |
| Mixins that needed a different target or signature | about 30 of 130; 2 not available |

Results of the in-game self test (the same checks as 26.3, which passes 395 of 395):

| Build | Result |
|---|---|
| Fabric 1.21.11, development run | 382 of 382 |
| NeoForge 1.21.11, development run | 382 of 382 |
| Fabric 1.21.11, release jar (intermediary names) | everything except script engine checks and reflection by Mojang name |

Things that were learned on the way, useful for the next version:

- Compile errors are only a first estimate. The javac default stops after import errors, and mixins fail at runtime, not
  at compile time: `tools/version-probe/mixincheck.py` checks every mixin target and handler signature against the game
  jar in seconds, and caught most of them before a run.
- A build that remaps (Fabric on an obfuscated version) must run the mixin annotation processor explicitly when the mixin
  configs are generated (Loom finds them only in the source folders at configuration time), and a mixin with
  `remap = false` loses the remapping of its `@At` targets too.
- Mojang's own names differ from the intermediary ones for lambdas (`lambda$x$3` against `method_NNNNN`).
- NeoForge 21.11 ships an older MixinExtras that fails on some injectors; nest a current one.
- Scripting on an obfuscated runtime exposes the obfuscated names. NeoForge does not have this limit.
- The self test is sensitive to window focus (the integrated server pauses when the window loses it), which showed up
  as groups of timeouts that were not bugs.

Still to do for 1.21.11: the Kotlin add-on, the dedicated-server self test, a release-jar self test for NeoForge, and
HUD Tweaks' picture-in-picture bounds.

## Next versions

1.20.6 needs the same layer plus the subsystems listed above (input events, render pipelines, `DeltaTracker`,
`ResourceLocation`, the older NBT getters). With the tooling in `tools/version-probe` and the rule files as a model,
start with `probe.sh 1.20.6` and work through the errors per file; the rest follows the 1.21.11 order.
