# Avalanches: implementation handoff

Add avalanches to the Seasonal Changes mod (Minecraft 1.7.10 Forge). Deep snow on steep ground can break loose, run downhill, pile up around whatever is in the way, and bury players. Follow `CLAUDE.md`. The user is on the **Laptop**, so use those reference paths. Do not commit unless asked.

Written against commit `c4cdbd1`. Facts about existing code and vanilla were checked in source, except where marked **verify**. Numbers are starting points and have not been tuned in game.

## 1. Scope

**Decided by the user**
- Avalanches pile up around player builds. They never break or replace them.
- Include all of: unstable slopes, natural / explosion / player triggers, a moving front, being carried and hurt, burial, warning sounds and powder cloud, `/avalanche`, and heavier snow on the sheltered side of ridges.
- Natural slides are rare. Player-triggered ones are the main danger.
- Smashing weak blocks (glass, fences) may come later as an option. **Do not build it now.**

**Chosen in this spec** (tell the user if you deviate)
- Overworld only (`dimensionId == 0`).
- Natural slides happen only during a blizzard. Explosions and players can set one off whenever the snow is deep enough, in any season.
- Moving snow is shown with particles, not moving blocks. Real snow blocks change where snow is picked up and where it stops.
- Trees stop snow and hold slopes together. They are never broken.

## 2. Critical points

Read these before writing code. Each one causes a serious bug if missed.

1. **`getPrecipitationHeight` returns the treetop under trees.** Leaves block movement, so in a forest it gives the canopy, not the ground. Use the ground finder in section 4. Elsewhere it returns the Y of the *bottom* snow cell, because snow layers do not count.
2. **Leaves are the only solid block to walk down through.** Going through any other would find the floor inside a house and fill the house with snow. A roof must count as the ground of its column. That is what makes builds act as walls.
3. **Snow cannot rest on everything.** `BlockSnow.canPlaceBlockAt` needs leaves, a full snow block, or an opaque cube below, and refuses ice and packed ice. Snow forced onto glass, slabs, fences or ice disappears at the next neighbour update. Always ask `canPlaceBlockAt`. The one exception is ice and packed ice: avalanches cover them, and `MixinBlockSnow` stops that snow from disappearing.
4. **Never replace a block other than air, `snow_layer`, `tallgrass` or `deadbush`.** Torches, rails, redstone, crops, signs and flowers all stay.
5. **Removing deep snow can release water.** Snow of 2 or more layers is a wall to land water. We write with flag 2, which wakes nothing. When a cell drops below 2 layers and has water beside or above it, call `CellularWater.wake` on **that water's cell**. Do not wake cells with no water beside them.
6. **Snow does not suffocate players.** `isEntityInsideOpaqueBlock` needs a normal cube, and snow layers are not one. Burial needs its own check.
7. **Players move on the client.** Setting a player's motion on the server does nothing useful. Send a packet and push the local player in client code, as `BlizzardClient.push` does. Mobs are pushed on the server.
8. **Damage resets the client's motion.** `attackEntityFrom` marks the velocity as changed, and the server then sends its own, out-of-date motion. Hurt carried players only every 10 ticks, and have the client apply its push every tick so it recovers. **Verify** that it does not feel jerky.
9. **Packet handlers run on the network thread.** They may only write `volatile` fields or add to a concurrent queue. No world, player, particle or sound calls. Nothing a dedicated server loads may reference `net.minecraft.client.*`.
10. **Never load chunks.** Check `chunkExists` before every column read. An unloaded column is a wall.
11. **Settle slides before the final save.** `WorldEvent.Unload` fires *after* `saveAllWorlds`, so it is too late. Use `FMLServerStoppingEvent`, which fires before it, in a new `@Mod.EventHandler` method in `SeasonalChanges`.
12. **Do not start a slide inside an explosion event.** `ExplosionEvent.Detonate` fires before the blocks are destroyed. Queue the position and handle it on the next world tick. Ignore it when `world.isRemote`.
13. **Mask snow metadata with `& 7`.** Layers = `(meta & 7) + 1`. A full cell is 8.

## 3. Structure

New package `com.seasonalchanges.avalanche`. Names are suggestions.

| Class | Side | Job |
|---|---|---|
| `SlopeRisk` | pure Java | Scores how ready a column is to slide, unit tested |
| `Slide` | pure Java | One moving avalanche: picks up, moves and drops snow, unit tested |
| `SnowGround` | pure Java interface | What the two classes above need to know about the world |
| `WorldSnowGround` | server | `SnowGround` on a real world: ground finder and snow writes |
| `Avalanches` | server | World tick, triggers, running slides, packets, shutdown |
| `SlideVictims` | server | Pushes and hurts what the front hits |
| `Burial` | both, no client imports | How deep an entity is in snow |
| `CommandAvalanche` | server | `/avalanche` |
| `AvalancheMessage` | both | Where the front is, for sound and particles |
| `CarriedMessage` | both | Tells one player which way they are being dragged |
| `AvalancheView` | both, no client imports | What the server last sent |
| `client.AvalancheClient` | client | Push, burial slowdown, sound, powder |

`SnowGround` follows the pattern of `WaterGrid` and `VanillaWaterGrid`: the rules stay testable without Minecraft.

```java
interface SnowGround {
    /** Height of solid ground in blocks (Y of the first space above it), or WALL if unloaded. */
    int ground(int x, int z);
    /** Layers of snow lying on it. */
    int snow(int x, int z);
    /** Whether snow can rest here. False on glass, ice, water, torches, crops... */
    boolean holds(int x, int z);
    /** Whether snow that comes to rest here is swallowed: water. */
    boolean swallows(int x, int z);
    /** Whether a tree trunk stands within this many blocks. */
    int trunksNear(int x, int z, int radius);
    /** Takes up to this many layers. Returns how many were really taken. */
    int take(int x, int z, int layers);
    /** Lays up to this many layers. Returns how many were really laid. */
    int give(int x, int z, int layers);
}
```

`take` and `give` change the world at once and report what really happened. The slide never keeps its own copy of the resting snow, so a player digging or a blizzard snowing at the same time cannot create or lose snow.

**Reuse**
- Packets go on the existing `"seasonalchanges"` channel in `Blizzard.registerPackets`, with the next free ids, 2 and 3 (0 and 1 are taken). `Blizzard.send` and `Blizzard.data` are package-private, so make the ones you need public.
- Copy the patterns of `CommandBlizzard`, `BlizzardView`, `SnowflakeFX` and `WindSound`.
- Register client events in `ClientProxy`. World ticks are on the FML bus. Explosion and block-break events are on `MinecraftForge.EVENT_BUS`.
- Do not use `SectionSync`: it is package-private to the water code.

## 4. Reading and writing snow (`WorldSnowGround`)

**Ground finder**
1. Return `WALL` if the chunk is not loaded.
2. Start at `getPrecipitationHeight(x, z)`.
3. While the block below is leaves (`isLeaves`), or air or another block that does not block movement, move down, but **only if step 3 began on leaves**. Stop at the first block that blocks movement or is liquid.
4. The space above that block is the ground.

A trunk stops the search, so its column is as high as the trunk and acts as a wall. A house under a tree stops it at the roof. Known gap: a roof made only of leaves is not recognised as a roof. Mention it to the user; do not work around it.

**Snow depth:** count upward from the ground through full `snow_layer` cells, plus the partial cell on top.

**Holds:** true if the ground cell is `snow_layer`, or if it is air, tall grass or dead bush and `Blocks.snow_layer.canPlaceBlockAt` agrees. Snow passes over a column that does not hold, but cannot stay there.

**Writing**
- `take`: from the top cell downward. `give`: from the lowest cell with room upward. Stop at anything that rule 4 of section 2 does not allow, such as the underside of leaves.
- Use `setBlockMetadataWithNotify(..., 2)` when a snow cell already exists and `setBlock(..., 2)` when it does not. Drop no items.
- `give` ignores entities standing there. Unlike in `SnowFall`, burying them is the point.
- Cap what a slide adds to a column at `maxDebrisLayers`, not counting the snow already there.
- Block light is ignored. Vanilla later removes snow that lies in light above 11, which is fine.
- After `take`, do the water check from critical point 5.

Cache ground heights inside one slide, keyed by x and z packed into a long. (`ChunkKeys` is package-private to the water code; write your own two lines.) Clear the cache when the slide ends. If a player builds in the path during those few seconds, `give` still protects the blocks.

## 5. Unstable slopes (`SlopeRisk`)

`score(ground, x, z)` returns 0 to 1.

1. **Slope:** for each of 8 directions, read the ground 2, 4, 6 and 8 blocks away. Skip a direction if any reading is higher than the one before it. `drop` is the fall over the whole distance, in blocks. Keep the steepest direction. Diagonals cover more ground, so divide their drop by 1.4.
   - `steep = clamp((drop - 3) / 5, 0, 1)`. A 4-block fall starts to count, and 8 blocks (45 degrees) is full.
   - Comparing direct neighbours would not work: Minecraft slopes are steps, so most neighbours are level.
2. **Load:** average snow depth of the column and its 4 readings downhill. `load = clamp((average - 4) / 10, 0, 1)`. Natural single-layer snow must always score 0.
3. **Trees:** `anchor = max(0, 1 - 0.25 * trunks within 4 blocks)`. Four trunks hold a slope completely. Work this out last, only if `steep * load > 0`, because it is the costliest part.

`score = steep * load * anchor`

## 6. Triggers (`Avalanches`)

| Trigger | When checked | Chance |
|---|---|---|
| **Natural** | During a blizzard, every 100 ticks per player: 4 random columns 16 to 64 blocks away | Score of 0.7 or more, then `naturalChancePercent` |
| **Walking** | Every 10 ticks per player on the ground, not creative-flying | `score * score * playerChancePercent`. Double when sprinting, a quarter when sneaking |
| **Digging** | `BlockEvent.BreakEvent` | Same as walking, times 2 |
| **Explosion** | `ExplosionEvent.Detonate`, handled next tick | Always, from the highest-scoring column within 24 blocks if it scores 0.25 or more. Sample every 3rd column |

**Release**
1. Send the warning (section 9) and wait `warningTicks`. For explosions, wait 10.
2. Check the score again. The slope may have changed.
3. Flood-fill from the trigger over connected columns scoring at least 0.25, up to `maxReleaseColumns`.
4. If fewer than `minReleaseColumns` (default 12) columns were found, stop: only the crack is heard. This avoids a stream of tiny slides.
5. From each column take everything but 1 layer, and start a `Slide` with it. The snow left behind keeps the slope white and too shallow to slide again soon.

At most 3 slides run at once. Ignore new triggers beyond that, and any trigger within 32 blocks of a slide that is pending or running.

## 7. Movement (`Slide`)

The slide is a map from column to `{mass, directionX, directionZ, energy}`. Mass is whole snow layers. Released columns start with the direction of their steepest slope and energy 4.

**One step, for each active column, from the highest surface to the lowest:**
1. **Pick up:** if the ground falls at least 3 blocks over the next 8 in the travel direction, take up to 2 layers of resting snow, leaving at least 1. Stop picking up at `maxMass`.
2. **Find targets:** look at the 8 neighbours. `height = ground * 8 + snow + moving mass`. The weight of a neighbour is how far its height lies below this column's height, including this column's own mass.
   - Double the weight of the neighbour straight ahead, add half for the two beside it, and leave out the three behind.
   - If the energy is above 0, the neighbour straight ahead may be level or up to 8 layers higher, with a weight of at least 1. This carries snow across flat ground and over small steps.
   - A neighbour higher than that is a wall. So is `WALL`.
3. **Move:** share the mass between the 3 best targets by weight. Use whole layers, and give the remainder to the best one, so nothing is lost to rounding.
4. **Energy at the target:** `energy + blocks fallen - friction`, capped at 20, with `friction` 0.45 a step on a slope and 1 once the ground no longer falls 2 blocks over the next 8, so that snow in a valley stops instead of milling about. Where streams meet, average energy and direction by mass.
5. **Stop:** mass with no target, or with no energy left and no neighbour whose resting snow lies at least a block lower, comes to rest through `give`. The slide never picks up from a column it has laid snow on.

**Coming to rest**
- What a column cannot take goes to its lowest neighbour that holds snow and is not a wall. Repeat for at most 48 columns. Destroy whatever is still left, and count it.
- After resting, if a column stands more than 6 layers above a neighbour, pass on half the difference, for at most 4 rounds. This turns spikes into a rounded pile. Do it straight after each column rests, not at the end of the step: a step can take many ticks, and players would see the spikes appear and vanish.
- On a column that swallows (water), the mass is removed and counted.

**Piling around builds needs no special code.** A wall's column is higher than the front, so the snow stops against it or flows round it. It goes over only once the pile is as high as the wall, and then lies on the roof if the roof can hold snow. Interiors are never touched, because the roof is the ground of those columns.

**Conservation rule, tested:** `picked up = moving + laid down + swallowed + destroyed`, at every step.

**Timing**
- One step every 2 ticks is 10 blocks a second, against about 5.6 for a sprinting player. Take one step every 4 ticks for the first 5 steps, so the front gathers speed.
- A slide ends when no mass is moving, or after 400 steps, when everything still moving comes to rest.
- All slides together share `budgetMillis` a tick. A step may spread over several ticks: keep the list of columns still to do, and write results into a second map that replaces the first when the step is complete. A slow computer then gets a slower avalanche, not lag.

**Shutdown:** in `FMLServerStoppingEvent`, bring every slide to rest without the time budget. Clear all static state afterwards, or it leaks into the next single-player world. A crash loses only the snow that was moving; accept that and do not save slides.

## 8. Being hit and buried

**Hit** (`SlideVictims`), after each step, for living entities within the slide's bounds whose feet are between the column's ground and `snow + mass` layers above it, plus 1 block:
- `force = clamp(mass / 16, 0.2, 1)`.
- **Mobs:** add `direction * 0.35 * force` to their motion. Skip mobs with a rider. If riding, push the vehicle instead.
- **Players:** send `CarriedMessage(directionX, directionZ, force)` after each step in which they are hit. Skip players who cannot be hurt (`capabilities.disableDamage`).
- **Damage:** every 10 ticks, `1 + 3 * force`, halved when energy is below 4. Use a custom `DamageSource("seasonalavalanche")`, not bypassing armour. None on Peaceful, or when `damage` is off.

**On the client:** while the last `CarriedMessage` is less than 10 ticks old, move the player's horizontal motion towards `direction * 0.5 * force` by 0.15 a tick. Running sideways must still work, so do not lock movement or controls. No push when flying, riding or spectating a different world.

**Buried** (`Burial`): the eye position is inside a `snow_layer` cell and below the top of its layers. No slide needs to be running, and it does not matter how the snow got there.
- **Cold:** in `ColdExposure.update`, take the larger of the storm's gain and `100 / buriedSecondsToFreeze` per second, before the heat check. `gain` is currently 0 without a blizzard, so burial has to be its own source. Leather armour reduces it as usual. It then follows the existing meter, effects and damage, including the `cold.enabled` and `cold.damage` settings.
- **Movement:** the client multiplies horizontal motion by 0.4 each tick while buried, and by 0.7 while only the legs are in snow of 5 or more layers in their own cell.
- **View:** none in this version. The frost overlay appears as the meter rises.

Vanilla entities are not stopped by a collision box they are already inside, so a buried player can move within their own cell, sink to the bottom of the snow they are in, and is walled in by the snow around them. **Verify** that they can dig out in every direction, by hand and with a shovel, that they do not fall through the world, and that the server does not log "moved wrongly" over and over.

## 9. Warning, sound and visuals

**Server to client:** `AvalancheMessage` to players within 128 blocks.
- On a trigger: id, position, state `CRACK`.
- Every 4 ticks while running: id, state `RUNNING`, total mass, and up to 48 points of the front (highest mass first), each with position, direction and mass. Send positions as short offsets from one origin.
- At the end: id, state `ENDED`. The client also forgets a slide it has not heard of for 40 ticks, and all slides on disconnect or world change.

**Sound** (client)
- `CRACK`: one sharp crack and one deep "whumpf" at the trigger point, whether or not the slope then releases.
- `RUNNING`: one looping `MovingSound` per slide, placed at the nearest point of the front. Volume follows mass. It must be heard from about 96 blocks, further than the 16 blocks a player can see in a blizzard. The sound is the main warning.
- The mod has no sound files yet. Use vanilla placeholders (`dig.snow` and `random.explode` at low pitch for the crack, `minecart.inside` at low pitch for the rumble), and tell the user real files are needed: `avalanche_crack.ogg` and `avalanche_rumble.ogg`. They must be **mono**, or the game cannot place them in the world.

**Powder cloud** (client)
- Based on `SnowflakeFX`, but larger, slower and longer lived, spawned at the front points and thrown forwards and up. `SnowflakeFX` removes itself below the precipitation height, so under trees it would vanish; leave that check out.
- Respect the particle setting. At most 300 new particles a tick for all slides together, and none beyond 64 blocks.
- The blizzard already fills the 4000-particle limit, and vanilla drops the oldest. **Verify** that the cloud still shows during a storm. If it does not, cut the snowflake count while a slide is within 64 blocks.

## 10. Sheltered-side loading (its own stage)

Today `SnowDepth.kind` returns `DRIFT` if the ground is higher **either** upwind or downwind, so both sides of a ridge load the same. Real slopes load on the side sheltered from the wind, which would let players judge danger from the storm's wind direction.

- Higher ground **upwind** (sheltered side): stays `DRIFT`, 2 layers a pick up to `maxDriftLayers`.
- Higher ground **only downwind**, rising 2 or more blocks right beside the column: stays `DRIFT`. This is a wall facing the wind, and snow should still pile against houses.
- Higher ground only downwind, rising gently: new kind `WINDWARD`, 1 layer a pick up to `maxLayers`.

`kind` needs the height of the ground directly downwind as an extra argument. `SnowFall.change` already reads it at step 1. Update `SnowDepthTest`: the case `kind(64, 60, 70, false)` now depends on that height.

**This changes how blizzard snow looks.** Slopes facing the wind end up with half as much snow. Tell the user when you deliver this stage. Snow already lying in a world is not removed.

## 11. Command

`/avalanche`, permission level 2, in the style of `CommandBlizzard`, with usage text in `en_US.lang`.

| Command | Does |
|---|---|
| `/avalanche trigger` | Releases the highest-scoring slope within 24 blocks. Ignores chances, but not the 30-column minimum. Says why if nothing moves |
| `/avalanche check` | Score where the player stands, with slope, load and trees shown separately |
| `/avalanche stop` | Brings all slides to rest at once |
| `/avalanche status` | Running slides, moving mass, active columns, snow picked up / laid / swallowed / destroyed, milliseconds a tick (average and worst) |

Tuning depends on `check` and `status`, so build them in stage 1 and 2, not last.

## 12. Config

Add to `Config.java` in the existing style, with plain descriptions.

| Category | Key | Default | Range |
|---|---|---|---|
| avalanche | enabled | true | |
| avalanche | naturalChancePercent | 2 | 0 to 100 |
| avalanche | playerChancePercent | 8 | 0 to 100 |
| avalanche | explosions | true | |
| avalanche | warningTicks | 30 | 0 to 200 |
| avalanche | maxReleaseColumns | 400 | 30 to 4000 |
| avalanche | minReleaseColumns | 12 | 1 to 4000 |
| avalanche | maxMass (layers) | 12000 | 100 to 100000 |
| avalanche | maxDebrisLayers | 32 | 8 to 160 |
| avalanche | budgetMillis | 10 | 1 to 40 |
| avalanche | damage | true | |
| avalanche | buriedSecondsToFreeze | 30 | 5 to 3600 |

With `enabled` off, nothing is checked and `/avalanche trigger` says so.

Add `death.attack.seasonalavalanche=%1$s was swept away by an avalanche` to `en_US.lang`.

## 13. Lag spots

| Spot | Why | Limit |
|---|---|---|
| **Snow writes** (biggest) | A slide can change over a thousand columns. `setBlock` also runs a light check | Shared time budget, metadata writes where possible |
| **Chunk redraws** | Each batch of changes redraws a chunk section on every client | Short-lived, so accepted. Measure it |
| **Melting debris** | A deep pile becomes a lot of water in spring | Existing melt interval and backlog guard. Nothing new needed |
| **Waking water** | Exposed water starts to flow | Only wake water beside snow that was removed |
| **Slope checks** | Each score reads up to 33 columns, plus the tree search | Few samples. Tree search last |
| **Explosion search** | 24 blocks around, for every explosion | Every 3rd column. Handle one explosion a tick and merge those within 16 blocks, or a TNT chain will stall the server |
| **Entity search** | Large mob farms | One box query per slide per step, then look up each entity's column |

With no slide running, the cost must be almost nothing.

## 14. Build order

Stop after each stage, run `./gradlew spotlessApply build`, list the changed files, and let the user try it in game.

1. **Risk:** `SnowGround`, `WorldSnowGround`, `SlopeRisk`, config, `/avalanche check`. *Done when* steep deep snow scores high, flat ground, thin snow and forests score near 0, and standing under a tree or on a roof gives sensible numbers.
2. **Slide:** `Slide`, release, `trigger`, `stop`, `status`, shutdown. *Done when* a triggered slope runs out onto flat ground and leaves a rounded pile, **a test house in the path has snow against its walls, no broken blocks and none inside**, torches, rails and crops survive, the counts in `status` add up, and quitting in mid-slide loses no snow.
3. **Danger:** hits, carrying, damage, burial. *Done when* a player is swept downhill, can escape sideways, can be buried, freezes if they stay, and can dig out.
4. **Senses:** packets, sound, powder. *Done when* a slide is heard before it is seen in a blizzard, and a dedicated server starts without a class error.
5. **Triggers:** natural, walking, digging, explosions. *Done when* TNT clears a loaded slope from a distance, sneaking is clearly safer, and ordinary play in snowy hills does not set off slides all the time.
6. **Sheltered side:** section 10.

Stage 5 comes after 3 and 4 on purpose: nothing should set off slides by itself until they can be seen, heard and survived.

**Unit tests** (JUnit 4, like the existing ones, with an array-backed `SnowGround`)
- `SlopeRisk`: flat, gentle, steep, thin snow, single layers, trees, a pit between two readings.
- `Slide`: snow is conserved at every step on random terrain; it runs down a slope and stops on the flat; it stops at a tall wall and flows round a small house; it goes over a wall once the pile reaches the top; columns that do not hold snow stay empty; water swallows it; unloaded columns are never written; the result is the same however the budget splits the steps.
- `SnowDepth`: the new `WINDWARD` cases.

**Performance check** after stages 2 and 5: use Spark during the largest slide you can trigger, and during a blizzard with no slide. Report the numbers. Slides should stay near their 10 ms budget. A single column cannot be interrupted, so small overruns are expected.

**Code rules:** Java 8 APIs only (modern syntax compiles, newer library calls do not), 1.7.10 Forge only, no new dependencies, no unrelated refactoring. Do not change `SnowFall`, `SnowMelt` or the water code beyond what this document names.
