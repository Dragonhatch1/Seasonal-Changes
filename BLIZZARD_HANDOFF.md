# Blizzard: implementation handoff

Build a dangerous, overworld-wide blizzard for the Seasonal Changes mod (Minecraft 1.7.10 Forge). Follow `CLAUDE.md`; the user is on the **Main PC**, so use those reference paths. Do not commit unless asked.

Written against commit `d45c7bb`. Facts below about existing code and vanilla were checked in source, except where marked **verify**. Numbers for defaults are starting points and have not been tuned in game.

## 1. Scope

**Decided by the user**
- Blizzard only. No season clock, calendar or biome temperature changes. Those come later.
- One blizzard state for the whole dimension. No moving storm front.
- Include all of: whiteout, deep snow, drifts, wind, cold, and melt into water.
- Blizzards must be dangerous.

**Chosen in this spec** (config or easy to change; tell the user if you deviate)
- Overworld only (`dimensionId == 0`).
- Effects apply only where it is cold enough to snow. Warm biomes keep ordinary rain during a blizzard.
- Sleeping through the night ends the blizzard, because vanilla clears the weather then.
- Players take cold damage. Mobs are pushed by wind but take no cold damage.
- With no seasons, melt runs in clear daytime weather after a storm, and only on snow 2 or more layers deep.

## 2. Critical points

Read these before writing code. Each one causes a serious bug if missed.

1. **Water destroys snow and drops snowballs.** `VanillaWaterGrid.canWashAway` accepts `snow_layer`, and `write()` calls `dropBlockAsItem`, which gives up to 8 snowballs per block. Meltwater crossing a snowfield would delete it and spawn piles of item entities. Do section 5 **before** any snow or melt work.
2. **Never melt single layers.** Cold biomes are covered in natural one-layer snow that cannot be told apart from ours. Melting it would flood every snowy biome. Melt only cells with `(meta & 7) >= 1`.
3. **Packet handlers run on the network thread** in 1.7.10. The handler may only write `volatile` fields. It must not touch the world, player, particles or sounds.
4. **Keep client classes off the server.** The mod has no proxy yet, so add `@SidedProxy`. Nothing loaded by a dedicated server may reference `net.minecraft.client.*`, including the message handler.
5. **Do not edit or mixin `renderRainSnow`.** Angelica cancels it at HEAD and draws weather itself. Also do not set a custom weather renderer on the provider: Angelica hands over to it and vanilla snow stops drawing. Use Forge fog events and our own particles.
6. **Do not cancel `FogDensity`.** Cancelling skips the code that sets the fog mode. Use `RenderFogEvent`, which fires after vanilla sets linear fog, and set `GL_FOG_START` / `GL_FOG_END`. It does not fire underwater, in lava, in cloud fog or while blind, which is what we want.
7. **Scale the fog colour by the existing brightness.** `FogColors` arrives with day/night already applied. Pure white would glow at night.
8. **`getPrecipitationHeight` ignores snow layers.** It returns the Y of the *bottom* snow cell, because snow does not block movement. Walk upward to find the top of a stack.
9. **Do not use `canBlockSeeTheSky` for shelter.** It is based on light opacity, so a glass roof counts as open sky. Compare the player's head Y with `getPrecipitationHeight`.
10. **Players move on the client.** Push the local player in client code. Setting a player's motion on the server does nothing without velocity packets, and those cause rubber-banding.
11. **Never load chunks.** Drift checks look at neighbouring columns. Check `chunkExists` first, or skip the column.
12. **Mask snow metadata with `& 7`.** Layers = `(meta & 7) + 1`.

## 3. Structure

New package `com.seasonalchanges.blizzard`. Names are suggestions.

| Class | Side | Job |
|---|---|---|
| `BlizzardCycle` | pure Java | Phase and intensity logic, no Minecraft classes, unit tested |
| `Blizzard` | server | World tick, saved data, starts and ends storms, syncs |
| `SnowFall` | server | Adds layers and drifts |
| `SnowDepth` | pure Java | Drift and depth rules, unit tested |
| `SnowMelt` | server | Turns deep snow into water |
| `ColdExposure` | server | Player cold meter, slowness, damage |
| `WindPush` | server | Pushes mobs |
| `CommandBlizzard` | server | `/blizzard` |
| `BlizzardMessage` | both | Packet and handler |
| `BlizzardView` | both, no client imports | Volatile values last sent to this client |
| `client.BlizzardClient` | client | Fog, particles, sound, player push, frost overlay |

**One question, one place.** All effects ask `Blizzard.intensityAt(world, x, z)` (0 to 1). Today it ignores x and z. A moving storm can replace it later without touching the effects.

**Reuse:** `RainSchedule` (even, batched column picks), the player-radius pattern in `RainHandler`, the `Data extends WorldSavedData` pattern in `SeaLevel`, the command pattern in `CommandWater`, and `VanillaWaterGrid.setAmount` for meltwater. Do not use `SectionSync`: it is for hundreds of changes per chunk, and blizzard batches stay well under Forge's threshold of 64.

## 4. Storm state

- Phases: `IDLE -> BUILDING -> PEAK -> FADING -> IDLE`. Intensity ramps 0 to 1, holds at 1, then ramps to 0.
- Save phase, ticks left, wind angle, wind speed, and whether it was raining last tick. The last one stops a reload from rolling again.
- **Start:** when `worldInfo.isRaining()` goes from false to true, roll `chancePercent`. Read the `WorldInfo` flag, not `world.isRaining()`, which lags because it waits for rain strength to pass 0.2.
- **Keep it snowing:** at the start call `setRaining(true)`, and raise `setRainTime` to at least the time left in the storm. Vanilla then syncs the rain itself.
- **End early:** if the `WorldInfo` rain flag turns off (sleep, `/weather clear`, `/toggledownfall`), go straight to `FADING`. Never turn rain back on.
- **Wind:** pick one angle per storm and drift it slowly. Roll one speed per storm, from 1 to 8, which scales the push. Send both with the intensity. `StormRoll` decides in this order: length, then a speed to suit it (the shortest storms 5 to 8, the longest 1 to 4), then the snow layer interval from the speed (1000 ticks at speed 8, 5000 at speed 1).
- **Sync:** one small packet (target intensity, wind angle, wind speed) on phase changes, every 100 ticks during a storm, and on login, respawn and dimension change. Send 0 outside the overworld. The client eases towards the target each tick. Never send every tick.
- Reset the client values on disconnect, or the next world opens in a whiteout.
- **Command:** `/blizzard start [seconds] [speed] [layer ticks] | stop | status`, permission level 2. `status` shows phase, intensity, time left, wind, columns changed per tick, and milliseconds per tick.

## 5. Water changes (do this before snow)

Two small edits in `VanillaWaterGrid`:

1. **Deep snow is a wall to land water.** In `amount()`, after the existing sea check, return `-1` when the block is `snow_layer` with 2 or more layers. Leave `realAmount` and `canWashAway` alone, so the sea still floods snowy beaches and single layers still wash away as they do now.
2. **No snowballs.** In `write()`, skip `dropBlockAsItem` when the block is `snow_layer`.

**Why a wall, and not "water absorbs the snow":** absorbing adds water, which floods the next snow block, which adds more. One melted block would set off a chain reaction across the whole snowfield.

Known side effects: a bucket poured beside deep snow is held back by it. `floorAt` also counts snow as ground, so a lake first checked under deep snow may be measured slightly high. Report the second one if you see it; do not fix it here.

## 6. Snow build-up and drifts

Per tick during a storm, for each loaded chunk within `snow.radiusChunks` of a player, take that tick's columns from `RainSchedule`. Scale by intensity by skipping picks at random, not by changing the interval, which would make the schedule jump.

For each column:
1. Skip if any neighbouring chunk is not loaded.
2. Start at `getPrecipitationHeight` and walk up through full snow cells to the top.
3. Skip if it is not cold: use `world.func_147478_e(x, y, z, false)`.
4. Skip if saved block light is 10 or more, as vanilla does. Torches keep paths clear.
5. Skip if a living entity stands in the target cell. Raising the collision box under a player can sink them into the snow.
6. Work out the depth limit from the drift rules, and stop if it is reached.
7. Partial snow cell: raise it with `setBlockMetadataWithNotify(..., 2)`. Air, tall grass or dead bush: `setBlock` one layer with flag 2, if `Blocks.snow_layer.canPlaceBlockAt` agrees. No item drops. Never replace crops, flowers, rails, redstone or anything else.
8. **Refreeze thin water:** if the block below the target is non-sea water of 1 or 2 units resting on solid ground, replace it with that many snow layers. Otherwise the film left by an earlier melt blocks snow there for good.

**Drift rules** (`SnowDepth`), from ground heights 1 to 3 blocks upwind and downwind:

| Column | Layers per pick | Depth limit |
|---|---|---|
| Open ground | 1 | `snow.maxLayers` |
| Against or behind something at least 1 block higher | 2 | `snow.maxDriftLayers` |
| Higher than both sides (exposed) | 1 on a quarter of picks, and sometimes loses a layer, never below 1 | half of `maxLayers` |
| On leaves | 1 | 1 |

A column may be at most 3 layers deeper than its lowest neighbour, unless it is a drift against a wall, which may stand as high as the ground right beside it. This stops spikes.

## 7. Melt into water

**Changed since this plan:** snow now melts all year, down to a floor that depends on the biome and rises through winter (snowy biomes 1 to 6 layers, others 0 to 4), then falls during the thaw. A column loses a layer per `winterIntervalTicks` (no water), `intervalTicks` (thaw) or `summerIntervalTicks`. Single layers melt where the floor is 0. See `SnowDepth.floor` and `SnowMelt`. This replaces the "never melt single layers" rule.

- Runs when no blizzard is active, it is not raining, it is daytime, and `melt.enabled` is on.
- Uses `RainSchedule` with `melt.intervalTicks`, in the same radius as snowfall. Timed by a saved count of melting ticks, not world time: at a one-day interval, columns due at night would never melt.
- Take the **topmost** snow cell of the column. If it has 2 or more layers, convert that whole cell to the same number of water units with `grid.setAmount`. A snow layer and a water unit are both 1/8 of a block, so the height matches and nothing needs storing.
- `melt.waterPercent` scales the water. If it rounds to 0, remove the snow instead.
- On leaves, just remove the snow. Water would pour from every tree.
- `setAmount` wakes the water engine. Do not wake it again.
- **Backlog guard:** add a small public `CellularWater.waiting(World)` returning the queued cell count. Skip melting while it is above `melt.maxWaitingCells`.
- Put the "may it melt now" test in one method, so seasons can replace it later.

Expect some full meltwater blocks to freeze to ice in cold biomes. That is vanilla behaviour, so leave it.

## 8. Wind and cold

**Shelter**, 0 (exposed) to 1 (sheltered), recalculated every 10 ticks and cached:
- Roof: `getPrecipitationHeight(x, z)` is above the head.
- Windbreak: solid blocks within 4 blocks upwind at head height.
- Roof and windbreak = 1. Either one alone = 0.5.
- The wind's push (not the cold) stops completely behind a wall within 4 blocks, or behind high ground up to 64 blocks upwind that rises at least 1 block per 4 of distance (`Shelter.outOfWind`).

**Wind**
- Local player: small push each client tick, times intensity and exposure. Weaker when sneaking, none when flying in creative, riding or in water.
- Mobs: server side, only within 32 blocks of a player, each mob every 4 ticks. Skip mobs being ridden.
- Keep it weak enough that walking upwind always works.

**Cold meter**, 0 to 100 per player, stored in `player.getEntityData()` (saved on logout, cleared by death). Update every 20 ticks:
- Rises with intensity x exposure, only where it is cold. At full exposure with no armour, reaches 100 in about 90 seconds.
- Each leather piece cuts the gain by 20%, so a full set slows it but does not make you immune.
- Being wet doubles the gain.
- Falls at 2 a second when sheltered, 10 near heat. In the storm, heat takes 1.5 a second off the gain, so a gain above that (wet, little armour) still rises.
- **Heat:** fire, lava or a lit furnace within 4 blocks. Torches do not count. Only scan if saved block light at the player is 8 or more, and at most every 40 ticks.

| Meter | Effect |
|---|---|
| 40+ | Slowness I, frost at screen edges |
| 70+ | Slowness II, Mining Fatigue I |
| 100 | 1 damage every 2 seconds, ignores armour, can kill |

- No effect in creative. No damage on Peaceful or with `cold.damage` off.
- Use a custom `DamageSource` with a death message in `en_US.lang`.
- Send the meter to its player only when it changes by 5 or more, or reaches 0.

## 9. Visuals and sound (client)

- **Local strength** = synced intensity x coldness of the player's column x exposure, eased over about 2 seconds so doorways and biome edges do not pop. Indoors, where there is sky light, the wind drops to 15% but the fog keeps 60%, so the storm is still seen outside; none deep underground.
- **Fog:** at full strength, end at about 16 blocks and start at about 2. Only ever shorten the distance vanilla chose. Handle both sky (`fogMode < 0`) and terrain.
- **Colour:** blend towards pale grey-white times current brightness.
- **Particles:** our own `EntityFX`, blown along the wind, `noClip`, short-lived, removed when they pass below the column's precipitation height. Respect the particle setting and cap the live count.
- **Frost overlay:** vanilla's vignette texture tinted white, alpha from the cold meter. Restore GL state afterwards.
- **Sound:** one looping `MovingSound` whose volume follows strength. There is no wind sound yet, so use vanilla `minecart.inside` at low pitch as a placeholder and tell the user a real `wind.ogg` is needed.

## 10. Lag spots

| Spot | Why | Limit |
|---|---|---|
| **Chunk redraws from snowfall** (biggest) | Each batch redraws a chunk section on every client. Radius 6 is 169 chunks; at 16 batches per 3600 ticks that is about 15 redraws a second. Radius 10 is about 39. | Keep the batches of 16. Small radius. Cost rises with radius squared, so do not raise it casually |
| **Melt waking the water engine** | Every melted cell becomes moving water | Slow interval, backlog guard, never single layers |
| **Snowball items** | Up to 8 per washed-away block | Section 5 |
| **Neighbour updates** | Flag 3 wakes cables, redstone and snow checks | Flag 2 for all snow writes |
| **Light checks** | `setBlock` always runs one, even though snow has opacity 0 | Unavoidable for a first layer. Use metadata writes for every later layer |
| **Heat scan** | About 700 blocks per player | Light test first, every 40 ticks, stop at the first hit |
| **Shelter ray** | Costly each tick | Every 10 ticks, cached. Stagger players by entity ID |
| **Mob wind** | Large mob farms | Near players only, every 4 ticks |
| **Particles** | Vanilla drops old ones past 4000 per layer, so ours could push out others | Fills the 4000 cap, by choice |
| **Packets** | Per-tick sync to everyone | Phase changes plus every 100 ticks |

Also:
- Time snowfall and melt with `System.nanoTime()` and stop for the tick at `snow.budgetMillis`. Rotate the starting chunk so the same ones are not always cut off.
- Return at once when idle. No blizzard and no melt should cost almost nothing.
- Reuse arrays and avoid allocating per column.

## 11. Config

Add to `Config.java` in the existing style, with plain descriptions.

| Category | Key | Default |
|---|---|---|
| blizzard | enabled | true |
| blizzard | chancePercent (per snowfall or rain) | 25 |
| blizzard | minPeakSeconds / maxPeakSeconds | 300 / 1200 |
| blizzard | buildSeconds / fadeSeconds | 45 / 60 |
| blizzard | fogDistance | 16 |
| blizzard | snowflakes (client only, also in Mods > Config) | 4000 |
| blizzard.snow | overrideLayerInterval (also in Mods > Config) | false |
| blizzard.snow | overrideLayerIntervalTicks (used only with the override) | 3600 |
| blizzard.snow | radiusChunks (0 = every loaded chunk) | 6 |
| blizzard.snow | maxLayers / maxDriftLayers | 8 / 16 |
| blizzard.snow | budgetMillis | 2 |
| blizzard.melt | enabled | true |
| blizzard.melt | intervalTicks | 24000 |
| blizzard.melt | waterPercent | 100 |
| blizzard.melt | maxWaitingCells | 2000 |
| blizzard.melt | winterIntervalTicks | 72000 |
| blizzard.melt | summerIntervalTicks | 12000 |
| season | singleplayerWinterLengthDays (Minecraft days) | 30 |
| season | serverWinterLengthDays (real days, dedicated servers) | 7 |
| season | thawHours | 48 |
| blizzard.cold | enabled / damage | true / true |
| blizzard.cold | secondsToFreeze | 90 |

## 12. Build order

Stop after each stage, run `./gradlew spotlessApply build`, list changed files, and let the user try it in game.

1. **State:** cycle, saved data, packet, proxy, config, command. *Done when* `/blizzard start`, `status` and `stop` work, a storm survives a reload, and a dedicated server starts without a class error.
2. **Whiteout:** fog, colour, particles, sound. *Done when* it fades in and out, eases indoors, is dark at night, and works with Angelica with shaders off and on. **Verify** shaders: some packs ignore vanilla fog, in which case particles carry the effect. Report it, do not patch Angelica.
3. **Water edits:** section 5. *Done when* water stops at deep snow, no snowballs drop, single layers and beaches behave as before, and existing tests pass.
4. **Snow and drifts:** section 6. *Done when* walls gather drifts, nobody sinks into snow, and crops, rails and machines are untouched.
5. **Wind and cold:** section 8. *Done when* an unprotected player in the open dies, and a roofed, walled shelter with a fire is safe.
6. **Melt:** section 7. *Done when* deep snow becomes flowing water, single-layer snow never melts, and `/water stats` settles afterwards.

**Unit tests** (JUnit 4, like the existing ones): phase changes, ramps and early ending; drift chances and limits; layer-to-water conversion; cold gain and armour.

**Performance check** after stages 4 and 6: use Spark during a peak blizzard while standing still and while flying, and compare with ordinary snowfall. Report the numbers. Snowfall should stay within its 2 ms budget.

**Code rules:** Java 8 APIs only (modern syntax compiles, newer library calls do not), 1.7.10 Forge only, no new dependencies, no unrelated refactoring.
