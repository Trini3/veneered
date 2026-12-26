# Veneer

A Fabric mod for Minecraft 26.4 that adds **frame blocks**: shapes that take on the look of any block you put in them.
Make dirt doors, grass walls, glass stairs, or a slab that is half stone and half planks.

## How it works

- Craft **16 Frame Blocks** from 8 sticks around one plank. Put a frame block in a **stonecutter** to get any shape, or craft the usual shapes (slabs, stairs, walls, fences, gates, doors, pressure plates, buttons) with their normal vanilla patterns. Trapdoors use a 2×2 square instead, so they don't clash with walls.
- **Right-click a frame with a block** to make the frame look like that block. The block is used up and given back when you change or remove it.
- **Sneak + right-click with an empty hand** to take the block back out.
- Breaking a frame drops the empty frame and the blocks that were inside as separate items.

### Frames act like what's inside

- **Mining**: a filled frame mines like the hardest block inside it. Same hardness, same best tool, and the same slow-down if you use the wrong tool. An obsidian frame needs a diamond pickaxe to break quickly. An empty frame mines like wood.
- **Light**: a frame glows if the block inside glows (glowstone, sea lanterns, froglights...).
- **Transparency**: solid frames (block, slab, vertical slab, stairs, slopes) block light and hide the faces of blocks next to them when they hold a solid block. Holding glass, leaves or ice, they let light through.

### Shapes

Frame Block, Slab, Vertical Slab, Corner Block, Corner Slab, Quarter Slab (a quarter-height layer), Horizontal Quarter (half a slab), Vertical Quarter (a quarter-block pillar), Eighth Block (a half-size cube in one corner), Stairs, Half Stairs, Slope, Vertical Slope, Split Slope, Split Vertical Slope, Wall, Fence, Fence Gate, Door, Trapdoor, Pressure Plate, Button, Frame Panel (shaped like a glass pane), Framed Window, Grid Framed Window, Framed Window Pane, Grid Framed Window Pane, Framed Glass, Grid Framed Glass. Checkered Frame Block, Half-Checkered Frame Block, Checkered Frame Slab and Checkered Frame Vertical Slab hold two blocks in a checkerboard. Glowing Frame Block, Slab and Stairs always give off full glowstone light, whatever they hold.

### Diagonal frames

- **Frame Slope**: half a block cut along a diagonal that runs from the floor up to the ceiling (a ramp). Like stairs, it rises away from you, and hangs upside down when placed against a ceiling or the top half of a wall. The slope shows the top of the block inside (grass shows green), the sides show its sides.
- **Frame Vertical Slope**: half a block cut along an upright diagonal (a triangle seen from above), for diagonal walls. It fills the corner you look toward, so the diagonal faces you.
- **Split Frame Slope** and **Split Frame Vertical Slope**: a full block split along the same diagonals, with a different block in each half. Right-click a half to fill it. An empty second half shows a dark frame so you can see the split. Placing a slope into the open half of another slope (or a vertical slope into another) also makes the split block and keeps what the first one held.
- The diagonal and the selection outline follow the real slope. Collision follows it in 8 small steps (block shapes can only be boxes), which you walk up like a smooth ramp. Their full sides hold torches and hide the faces of blocks against them like a full block. The slope face shows one whole texture stretched over its length (about 1.4 blocks), so it lines up with the faces around it.

### Windows

- **Framed Window** and **Grid Framed Window**: a block of glass with a 2-pixel frame around every face, flat like vanilla glass. Right-click with a block to change the frame; the glass always stays glass. The grid window has a + across each face that takes the frame's look too. Windows next to each other hide the faces they share, like glass.
- **Framed Window Pane** and **Grid Framed Window Pane**: glass panes with a frame along the top, the bottom and each block edge, so a row of them reads as a row of window panes. They connect like vanilla glass panes (to each other, vanilla panes, iron bars and walls). The grid pane adds a bar across the middle and an upright bar in the centre.
- **Framed Glass** and **Grid Framed Glass**: the inset version, a frame the full depth of the block with the glass set in its middle, like a window in a thick wall. It stands upright facing you when placed, or lies flat as a skylight when you look steeply up or down. Framed glass side by side hides the frame sides it shares.
- Like glass, all of them let light and skylight through and don't suffocate you. Filling one with glowstone still makes it glow.

### Two-tone blocks

- **Slabs**: place a frame slab on top of another. Each half keeps its own look, so you can have stone on the bottom and planks on top. Right-click the half you want to change.
- **Vertical slabs**: place a second frame vertical slab against the open side of the first (the vertical half-and-half block). The two halves keep separate looks, which gives walls with a different inside and outside.

- **Half-and-half slabs**: place a second horizontal quarter into the empty half of the first. The slab is split down the middle with a different block on each side.
- **Half-and-half stairs**: place a second half stairs into the empty half of the first.
- **Corner blocks and corner slabs**: split 3/4 and 1/4, with the small quarter pointing toward you when you place it. Stand inside the room when placing a corner and the quarter lands on the inside corner, so it lines up with two-tone vertical-slab walls (outside look in the L, inside look in the quarter).
- **Checkered frames**: each one is split into half-size cells, and right-clicking a cell fills every cell of that colour. The pattern lines up across neighbouring checkered pieces, and two checkered slabs or vertical slabs together make a checkered block. The **Half-Checkered Frame Block** has one checkered half and one solid half (the solid half uses the same block as the light cells). Its checkered side faces the side you clicked when placing it: up when placed on a floor, down on a ceiling, outward on a wall. An empty checkered frame shows light and dark cells so you can see the pattern.

Directional blocks keep the orientation they'd get if you placed them normally: a log follows the face you click, a carved pumpkin faces you. Right-click again with the same block to re-orient it without using another item.

Doors, trapdoors and fence gates still open with an empty hand (or any item that isn't a block).

## Compatibility and performance

- No changes to vanilla blocks, models or rendering. Frames are the mod's own blocks, rendered through the Fabric Renderer API (works with Indigo and Sodium's Fabric Renderer API support).
- One small client-only mixin: it leaves Veneer's own block entities off vanilla's per-frame block entity list, since frames are drawn by the chunk mesh and have nothing to render there. It only skips Veneer block entities and changes nothing for anything else.
- Vanilla tags are only added to (`replace: false`).
- Frame block entities never tick. Each one stores up to two block states, and an empty second slot isn't written at all (under 5 bytes per frame in the compressed save file).
- Repainted frame geometry is cached per frame block state, per slot and per variant of the held block's model, so a two-tone frame needs one cached mesh per half instead of one per pair of blocks. Tint colours (grass, leaves, and modded blocks that use Fabric's tint factories) are computed once per block, so meshing a chunk of frames costs about the same as meshing the same vanilla blocks.
- Light emission is stored in 4 steps (0, 5, 10, 15) to keep the block-state count down. Glowing frames, whose light never changes, have no light property at all.

### Stress test

`VENEER_STRESS=1 ./gradlew runClientGameTest` builds about 64,000 filled frames (one in ten a two-tone double vertical
slab from a mix of 16 blocks), measures them, swaps every frame for the closest vanilla block and measures again.
Results land in `build/run/clientGameTest/veneer-stress.txt`. Its meshing figure drops hidden faces by each quad's cull
face with a per-side cache, like the renderer, so models that leave culling to the renderer are measured fairly; to
compare with an older version, copy the current stress test file into that checkout.

The cost that remains is the one any block entity has, and it's on the main thread: each time a section is rebuilt,
vanilla copies the whole chunk's block entity map for every section around it (`SectionCopy`), and on 26.3 Fabric's
block entity render data hook also scanned each neighbouring chunk's map three times with the same bounds
(`RenderRegionCacheMixin`; Fabric API for 26.4 scans each chunk once). On 26.3, in the stress test (about 2,500
frames per chunk), the two together took roughly 0.5 s of main-thread time per arrival, more than loading and meshing
the frames themselves, so chunks packed with thousands of frames take longer to load and re-mesh than plain blocks.
Neither is Veneer code; a mixin could narrow vanilla's copy to the section, but that would change vanilla rendering
code, so it was left out (2026-11-30).

## Building

Requires JDK 25.

```
./gradlew build      # jar ends up in build/libs
./gradlew runClient  # launch a dev client
```

## Recipes

- **16 Frame Block**: 8 sticks around 1 plank (any wood).
- **Stonecutter** (1 frame block): 2 slabs, 2 vertical slabs, 1 corner block, 2 corner slabs, 4 quarter slabs, 4 horizontal quarters, 4 vertical quarters, 8 eighth blocks, 1 stairs, 2 half stairs, 2 slopes, 2 vertical slopes, 1 split slope, 1 split vertical slope, 1 wall, 1 fence, 1 fence gate, 1 door, 1 trapdoor, 2 pressure plates, 4 buttons, 1 checkered block, 1 half-checkered block, 2 checkered slabs, 2 checkered vertical slabs. A split slope (or split vertical slope) also cuts back into 2 slopes (or 2 vertical slopes).
- **8 Glowing Frame Block**: 8 frame blocks around 1 glowstone. Glowing slabs and stairs come from the stonecutter (2 slabs, 1 stairs) or the usual slab/stairs patterns.
- **8 Frame Panels**: 3 frame blocks in a vertical column (or 2 from the stonecutter).
- **Framed Window**: 4 sticks in a diamond (above, below, left, right) around 1 glass. **Grid Framed Window**: 4 sticks in the corners around 1 glass.
- **16 Framed Window Panes** (or grid panes): 6 framed windows (or grid framed windows) in two rows of 3, like vanilla glass panes.
- **Stonecutter** (windows): 1 framed window → 1 framed glass, 1 grid framed window → 1 grid framed glass, and back the other way.
- **Crafting table**, vanilla patterns using frame blocks in place of planks: slab (3 → 6), stairs (6 → 4), wall (6 → 6), fence (with sticks, → 3), fence gate (with sticks), door (6 → 3), trapdoor (4 in a 2×2 square → 2), pressure plate (2 → 1), button (1 → 1).

## Known issues

- **Fixed 2026-11-14:** a Frame Panel build shared as a zip stopped worlds from loading. Its jar was built before the recipe fix and still used `"category": "decorations"`, which 26.3 rejects for crafting recipes (use `misc`, `building`, `redstone` or `equipment`). The GitHub Actions build was never affected.
- **Releasing:** ship jars only through `tools/package.sh`. It rebuilds the jar and refuses to copy it if its resources differ from the source. `runClientGameTest` does not rebuild `build/libs`.
- **Fixed 2026-11-14, recipe clashes:** wall, trapdoor and Frame Panel all used two rows of 3 frame blocks, so the crafting table could only ever give one of them. Trapdoor moved to a 2×2 square and the panel to a vertical column of 3; the wall kept the vanilla pattern. Veneer recipes can't clash with vanilla ones because they all take Veneer items. Test 0 in `VeneerClientGameTest` now crafts each Veneer recipe's grid and fails if any other crafting recipe (vanilla included) matches it, so check it after adding a recipe.
- **Checkered models:** generated by `tools/gen_checkered.py`, one model per facing instead of blockstate rotations, because a 90° rotation flips the checker parity and the empty frame's dark cells would stop matching `Checker.slot`. The pattern uses world axes so all checkered pieces line up. Each cell is its own element (4 quads per face instead of 1), a small cost only for these blocks.
- **GitHub Actions (2026-11-16):** the repo is private, so every minute counts against the account's shared 2,000 free minutes a month. `build.yml` is only a backstop: it runs on pull requests (not drafts, not docs/`tools/`-only), on `v*` tags (creates a release with the jar), and on "Run workflow" (jar artifact kept 3 days). Pushes straight to `veneer` don't run it, so to get a jar, open Actions > Build > Run workflow on `veneer`. One job on `ubuntu-latest`, no matrix, 8 minute timeout, and a newer push cancels the older run. GitHub bills each job rounded up to the whole minute (~1.5 min runs bill 2), so don't split it into more jobs. The Gradle cache is only saved by runs on `veneer` because a PR's own cache is only reusable by that PR. The sources jar is skipped in CI; the 26.x Loom has no `remapSourcesJar` task, so don't add `-x remapSourcesJar`. Keep a $0 Actions budget in billing so overage fails instead of charging.
- **Data formats (26.3 and 26.4):** loot tables use `condition` / `modifier` / `minecraft:match_block`. The older `conditions` / `functions` / `block_state_property` keys are silently ignored.
- **Frame inside a frame (fixed 2026-11-30):** right-click always refused it, but `/data`, NBT editors, schematics or other mods could still store one, and clients then crashed as soon as they asked its model for particles or material flags (breaking it, walking or landing on it): the held frame's model looks up the appearance at the same position, which is itself, forever. `VeneerLogic.canHold` now guards `VeneerBlockEntity.set` and `loadAdditional`, so saved and synced data is checked on both sides; it refuses block entity blocks too.
- **Light and opacity after commands and copies (fixed 2026-11-30):** `/setblock` and `/data` with frame data, structure blocks and creative pick-block copies load the data and call `setChanged()` without going through `set()`, so the frame kept `light=0` / `opaque=true` (a copied glowstone frame stayed dark, a copied glass frame hid the faces behind it). `setChanged()` now syncs both, but only for the block entity that is actually at its position, so a stale reference can't put a frame block back.
- **Frame data format:** `slot0` is always written (air when empty) because vanilla skips empty block entity updates, so clearing a frame would never reach clients. `slot1` is only written when filled, and a missing slot loads as empty, so older and newer versions read each other's saves. Since 26.3 `BlockState.CODEC` writes a default state as a plain id (`slot0:"minecraft:stone"`) and other states as `{id:"...",properties:{...}}`, so commands must use that form: `Name` / `Properties` (the chunk palette format) fail to load.
- **Re-meshing after frame data arrives:** `loadAdditional` only marks the frame dirty when its contents changed and its chunk is already in the client's chunk cache. Check that with `level.getChunkSource().hasChunk(x, z)`: `ClientLevel.hasChunk` always returns true. Frames that arrive inside a chunk packet are meshed with the whole chunk anyway, so marking 27 sections per frame there only slowed down loading.
- **Frame render cache:** each slot reseeds the random with the held block's own `getSeed(pos)` before picking its model parts, so a half shows the same variant (rotated grass, mirrored stone) the real block would at that spot, and `materialFlags` must reseed the same way or the renderer can skip a layer the quads use. Caches are per slot and keyed by the exact parts (by identity). The old per-pair cache was wiped whenever it reached 64 entries, so a varied build kept rebuilding it; `RecentCache` keeps recently used entries instead. Tint isn't baked in: cached quads carry tint index + 1 as their quad tag and a `QuadTransform` applies the held block's colour per position, vanilla tint sources first, then Fabric's `BlockColorRegistry` factories (the same order as Indigo).
- **Leaves in frames:** with Cutout Leaves off, vanilla draws leaves opaque (`ModelBlockRenderer.forceOpaque`). Frames holding leaves now do the same, like Fabric's default `emitQuads`.
- **Glowing frames have no `light` property** (`VeneerProps.fixedLight`, 522 fewer block states). Existing worlds load fine because unknown properties in saved block states are ignored, but a command naming `light=` on a glowing frame now fails.
- **Port to 26.4 (2026-12-10):** block sounds are now data-driven sound sets looked up through the level (`state.getSounds(level)`), and a set can leave a sound out, so `VeneerLogic.playBlockSound` plays only what's there, at vanilla's volume and pitch. `BlockSetType.OAK` became `DEFAULT_WOOD`, block entity save methods take `HolderGetter.Provider`, and the 4-argument `Block.getDrops` is gone. `Mth.clamp` is gone too; its replacement `Math.clamp` throws when min > max, so only use it with bounds known to be in order. Fabric API moved the terrain hook that sends block models through `emitQuads` from the renderer API into Indigo, so other renderers hook `SectionCompiler` themselves; Veneer's mixin (`handleBlockEntity`) is unaffected. Data formats and the save format didn't change, and the game test screenshots match 26.3.

- **Diagonal frames (2026-12-13):** block models can only be boxes, so the world geometry comes from code (`client/SlopeGeometry`, wrapped in `SlopeFrameModel` before `VeneerBlockStateModel`). Triangles are quads with the last vertex repeated. The JSON models (`tools/gen_slopes.py`, one per orientation, a 45° rescaled flat element for the diagonal and 1-pixel steps for the triangular sides) are only used for items, the breaking overlay and moving pistons. Test 9 in `VeneerClientGameTest` checks that every face of both lies in the half its slot covers and faces out of it, so a wrong turn or rotation sign in either fails the test. Diagonal faces pick the held block's texture from their nominal face (`textureFace`: up for a bottom slope, down for a top one, a side for vertical slopes), not from `lightFace`, which for a 45° normal depends on float ties. Slot splitting nudges face centres along the face normal for the same reason.
- **Slope shapes:** three sets of 8 steps (`Slopes.Fit`). The outline/click shape covers the whole slope, so every visible part can be clicked (with middle-height steps the top edge of the slope poked above the shape). Collision uses steps whose height matches the diagonal at each step's middle, so you stand within a pixel of the surface. Occlusion and support use steps that stay inside the diagonal plus 1/256-block plates on the full sides; without the plates the full sides weren't full (no torches, light leaked through a wall of slopes), and with bigger steps a neighbour's face could be hidden where the diagonal leaves a gap.
- **Slope outline:** vanilla can only draw a shape's box edges, which showed every step and looked like the slope stuck out of its outline. `SlopeOutline` cancels vanilla's outline through Fabric's `LevelRenderEvents.BEFORE_BLOCK_OUTLINE` for diagonal frames only and submits the real edges (split blocks: the cube plus the diagonal) as custom line geometry, copying vanilla's colour, width, high-contrast pass and render type choice from `LevelRenderer.submitBlockOutline`. If that method changes in a Minecraft update, check this still matches. Subclassing `VoxelShape` to change its edges was rejected: other mods (Lithium) special-case vanilla's shape classes.
- **Split slopes:** turning a slope into its split block keeps the block entity through `shouldChangedStateKeepBlockEntity` (checked on the new block with the old state), so the first half's contents survive without being dropped and re-added. The split block drops itself, not two slopes; the stonecutter turns it back into two. The diagonal faces between the two halves are kept apart (`SlopeFrameModel.INTERNAL_TAG`, faces `[2]`/`[3]` in `VeneerBlockStateModel`) and only drawn when the other half holds something that doesn't occlude (glass, leaves); an empty half counts as opaque.

- **Windows and framed glass (2026-12-16):** the glass faces are never repainted: `slotForPoint` returns `VeneerHolder.FIXED` for them (`Windows.java`), and `VeneerBlockStateModel` keeps them in their own mesh (`FIXED_FACES`) that is always drawn as the frame model's own quads. Clicks always go to slot 0 (`slotForHit`), so clicking the glass fills the frame. Models, blockstates, item icons, loot and recipes come from `tools/gen_windows.py`; test 10 in `VeneerClientGameTest` checks every glass face of every state lies where `Windows.java` says glass is, so keep the two in step. Flat windows are zero-thickness elements on the cube's surface (5 quads a face, 11 for grids), and `Windows.flatSlot` puts each face on the side it's nearest to, so it has no orientation. Their empty frame uses `textures/block/<name>_frame.png` (the frame texture's border plus a shaded +), which is also the pane icons' top layer: item models may only use one texture atlas (26.x fails to bake "Multiple atlases used in model"), so it lives in `textures/block/` next to `minecraft:block/glass`. Windows only hide faces against other windows, not against framed glass, whose open side would show the window's inside. A lone grid pane is only its centre post, which is all frame (no glass). Framed glass (the first version of the windows, kept at Trini3's request) lies flat only above 60° of look pitch (vanilla uses 45° for logs) so one placed on the floor a step ahead still stands up; its inventory icon is turned (gui yaw 190) to show the glass instead of solid frame sides.

## Automated test

`./gradlew runClientGameTest` starts a real client, places every frame shape, fills them (including a real
right-click and sneak-right-click), checks the data syncs to the client, that saved or synced data can't put a frame
inside a frame, and that breaking a frame drops its block, then saves screenshots to
`build/run/clientGameTest/screenshots`. On a headless Linux box, run it under `xvfb-run` with Mesa's Vulkan driver
(`mesa-vulkan-drivers`) installed. Since 26.4 the game skips CPU Vulkan devices such as Mesa's llvmpipe, and OpenGL
doesn't start under Xvfb, so allow it for that run only:
`JAVA_TOOL_OPTIONS=-Drenderpearl.vulkan.allowcpudevice=true xvfb-run -a ./gradlew runClientGameTest`. Don't put the
flag in `build.gradle`: on a machine with a real GPU, the game could then pick llvmpipe.
