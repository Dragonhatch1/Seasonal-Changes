# Seasons: implementation handoff

Add real seasons to the Seasonal Changes mod (Minecraft 1.7.10 Forge) and move the existing mechanics into them. Follow `CLAUDE.md`. The user is believed to be on the **Main PC**; confirm on startup as `CLAUDE.md` says. Do not commit unless asked.

Written against commit `791339e` **plus later changes that were still uncommitted** when this was last checked. Those are the user's work: do not revert or overwrite them. Together they already have the winter lengths, snow build-up, thaw, snowfall scaling, weather waits kept through sleep (`SnowSeason.waitAfter`), quicker snowfall when nights are slept through (`playedShare`) and `StormRoll`. Run `git status` and check for newer changes before following this. Facts about existing code and vanilla were checked in source, except where marked **verify**. Rates come from calculation or simulation and have not been tuned in game.

Mockup: `ClaudeReferences\SeasonalChanges-Mockups\seasons\index.html`. Open it before starting.

## 1. Scope

**Decided by the user**
- Four real seasons, with the existing mechanics sorted into them.
- Each season lasts **30 Minecraft days in single-player** and **7 real-life days on a server** by default. Both are config settings in the `season` category.
- Seasonal colours are a tint only, with an on/off setting, and leaves fall as particles in autumn.
- Server seasons **pause while the server is off**. Only running time counts towards the 7 days.
- Rivers and lakes freeze over in winter and thaw in spring.
- Full blocks of inland water dry too, so rivers slowly drain in summer.
- The sea has **no seasonal target**. Rain raises it, drying lowers it, and spring can peak at **4 to 5 blocks above normal** in both single-player and on servers. Drying can take it to **8 blocks below normal**.
- Blizzards happen only in winter and replace its thunderstorms. Ordinary snowfall never rolls for one.
- Winter snow reaches temperate biomes (forest, plains), not just cold ones. Jungle keeps its rain.
- One-deep lakes dry out completely in summer, and come back only if ordinary rain refills them.

**Recommended, seen by the user but not individually confirmed** (config or easy to change; tell the user if you deviate)
- Outside always-snowy biomes, 25% of melted snow becomes water.
- Players see a short message when the season changes. `/season` shows and sets it.
- Overworld only (`dimensionId == 0`).
- A LAN world counts as single-player. Only a dedicated server uses real days.
- Single-player days pass only while playing, and sleeping counts.
- New and existing worlds start in early spring.
- Winter snowfall does not raise the sea.

**Not in this version:** freezing of the sea; a calendar item; heat.

**Work one phase at a time (section 10).** Build and test each, then stop so the user can try it in game.

## 2. Critical points

1. **Sleeping rerolls the weather.** `WorldServer.wakeAllPlayers` calls `resetRainAndThunder`, which zeroes both weather timers. The next tick picks new waits of 12000 to 180000 ticks. Someone who sleeps every night is awake for about 12600 ticks a day, so it almost never rains. Simulated over a 30-day winter, that gave **zero** blizzards. The uncommitted `SnowSeason.waitAfter` already fixes this, but only in winter. Section 6 extends it to every season.
2. **`getFloatTemperature` has no world.** One hook there reaches rain, snow, and Angelica's own weather renderer, but also world generation, freezing and grass colour. Section 5 lists the calls that must keep the ordinary temperature.
3. **Do not let vanilla do the freezing.** `ChunkProviderGenerate.populate` calls `isBlockFreezable`, so chunks made in winter would get frozen oceans, which the shared sea level does not handle. Vanilla ice also never thaws from warmth, and forgets how much water it held. Keep vanilla's check on the ordinary temperature and do our own freezing (section 7).
4. **Rates are tuned for a 7-day season.** `SnowDepth.winterLayerInterval` already scales ordinary snowfall to the season length. Melting and the sea do not scale yet (sections 4 and 7).
5. **Use a separate clock for each mode.** `getTotalWorldTime` does not jump when players sleep; `getWorldTime` does, but commands can move it backwards.
6. **Biome colours are baked into chunk meshes.** They change only when a chunk is redrawn. Never redraw everything at once.
7. **Angelica builds meshes on other threads**, and reuses its colour event objects. Colour handlers may only read `volatile` or immutable values.
8. **Packet handlers run on the network thread** and may only store values, as in `BlizzardView`. Nothing a dedicated server loads may reference `net.minecraft.client.*`.
9. **Do not change the Java, Forge or Gradle versions.**

## 3. Structure

`Season.java` is the current placeholder. Move it to a new package `com.seasonalchanges.season`. Names are suggestions.

| Class | Side | Job |
|---|---|---|
| `Season` | both | Enum: `SPRING, SUMMER, AUTUMN, WINTER` |
| `SeasonMath` | pure Java | Position, temperature, build-up, rate scale and weather gaps. Unit tested |
| `Seasons` | server | Clock, saved data, sync. What the rest of the mod asks |
| `SeasonWeather` | server | Adjusts vanilla's weather timers |
| `SeasonTemperature` | both | The current temperature shift, read by mixins |
| `SeasonMessage`, `SeasonView` | both, no client imports | Packet, and what the server last sent |
| `CommandSeason` | server | `/season` |
| `client.SeasonClient` | client | Message on screen, colour redraws, falling leaves |
| `client.LeafFX` | client | One falling leaf |

Position is a `double` from 0 up to 4: the whole part is the season (0 = spring), the rest is how far through it. Early, mid and late are thirds of a season.

Callers of `Season.isWinter()` to move over: `Blizzard`, `CommandBlizzard`, `SnowSeason`. Register the season clock **before** `Blizzard` and `SnowSeason`.

## 4. Clock, config and rates

### Config, category `season`

| Key | Default | Meaning |
|---|---|---|
| `singlePlayerDays` | 30 | Minecraft days in each season, in single-player and LAN worlds. Minimum 1 |
| `serverRealDays` | 7 | Real-life days in each season, on a dedicated server. Only time the server is running counts. Minimum 1 |
| `thawPercent` | 30 | How much of spring the thaw takes |
| `temperateWinter` | true | Whether winter snow reaches temperate biomes |
| `seasonalWeather` | true | Whether seasons change how often it rains and storms |
| `freezeWater` | true | Whether rivers and lakes freeze in winter (section 7) |
| `seasonalColours` | true | Client only. Whether grass and leaves change colour with the seasons (section 8) |
| `showMessage` | true | Client only |
| `fallingLeaves` | 60 | Client only. Most falling leaves in the air at once. 0 turns them off |

The comment on each length must say that it is the length of **one season**, so a year is four times as long. Expose both lengths as whole numbers.

These replace `singleplayerWinterLengthDays`, `serverWinterLengthDays`, `winter` and `thawHours`. Carry over the two old lengths if the user has set them, and tell the user what was removed. Keep `winterLayerIntervalTicks`.

### Clock

`SnowSeason` already has a simple version of this for winter only. Move it into the season clock instead of keeping two, and remove `Blizzard.Data.seasonTime`.

Save `position` and `lastWorldTime` in a `WorldSavedData` named `seasonalchangesSeason`, following `Blizzard.Data`. Tick it at `Phase.END` on dimension 0.

Choose the mode with `MinecraftServer.getServer().isDedicatedServer()`.

- **Single-player:** `delta = getWorldTime() - lastWorldTime`. Limit it to 0 to 24000, as `SnowSeason` does now, and add `delta / (singlePlayerDays * 24000.0)`. Sleeping therefore counts, while `/time set day`, which goes backwards, does not. With `doDaylightCycle` off, count at least 1 tick per tick, as `SnowSeason` does now, so a locked time does not stop the seasons.
- **Server:** `delta` is the real time since the previous tick, from `System.nanoTime()`. Add `delta / (serverRealDays * 86400e9)`, counting at most 60 seconds per tick so a suspended computer does not skip ahead. Keep the previous tick's time in memory only, **never in the save**, and clear it when the server stops. The first tick after a start adds nothing, so seasons pause while the server is off. Using real time rather than ticks keeps a season at 7 days on a lagging server.
- Update `lastWorldTime` every tick in either mode, so moving a world between modes does not cause a jump.
- On first use, set `lastWorldTime` to now and the position to 0.
- Wrap at 4. Changing a length in the config keeps the position.

### Snow build-up

Work it out from the position instead of adding it up, so `/season set` takes effect at once:

- winter: progress through winter, 0 to 1
- spring: `max(0, 1 - progress / (thawPercent / 100))`
- otherwise 0

**Keep `playedShare`.** It speeds up ordinary snowfall when nights are slept through. Move `winterPassed`, `winterPlayed` and `playedShare` along with the clock, counting only in winter in single-player, as now. Keep its lower limit (`SnowDepth.MIN_PLAYED_SHARE`), so that setting the time cannot make it snow far too fast, and its reset to 1 on a dedicated server. `/season set` resets them.

Remove `Blizzard.Data.snowBuildup` and `SnowDepth.buildup`, and move their tests to `SeasonMath`. Old saves with that tag must still load.

### Rate scale

`scale = seasonTicks / 12096000.0`, where `seasonTicks` is `singlePlayerDays * 24000` or `serverRealDays * 1728000`. That is 1 for 7 real days, 2 for 14, and about 0.06 for 30 Minecraft days.

Multiply the three `blizzard.melt` intervals by `min(1, scale)`, with a floor of 1200 ticks, and say in their config comments that the values are for a 7-day season. Keep `winterLayerInterval` as it is, fed from the new season length times `playedShare`, as now. Longer seasons keep the 7-day melt speed, because blizzards come just as often and their snow must settle in between. Section 7 uses the **unlimited** `scale` for the sea: capped at 1, a 14-day season would leave the sea stuck near its highest level. Do **not** scale the blizzard's own layer interval or `raindropIntervalTicks`.

Shorter intervals mean more block changes. Snow and melt keep their `budgetMillis` limit; profile single-player with Spark.

## 5. Temperature

`shift = -0.75 * max(0, cos(2π * (position / 4 - 0.875)))`. It is coldest in the middle of winter and 0 from mid-spring to mid-autumn. It snows where the biome temperature plus the shift is below 0.15.

| Biome | Base | Snows |
|---|---|---|
| Ice Plains, Cold Taiga | 0, -0.5 | All year, as now |
| Extreme Hills, Taiga | 0.2, 0.25 | Roughly mid-autumn to mid-spring |
| Forest | 0.7 | Nearly all winter |
| Plains, Swamp | 0.8 | The middle two thirds of winter |
| Jungle, Mushroom Island | 0.95, 0.9 | Never: warm biomes are left out of the shift |
| Savanna, Desert, Mesa | 1.0 to 2 | Never |

With `temperateWinter` off, the shift is 0.

**Biomes with a base `temperature` of 0.9 or more get no shift.** RWG's jungle is 0.9, not vanilla's 0.95, and would otherwise snow at midwinter. Put this rule in one helper, used by the hook and by everything below that takes the shift back off.

**Hook:** a mixin on `BiomeGenBase.getFloatTemperature` that adds `SeasonTemperature.shift`, a `static volatile float`, to the returned value. Use `@Inject` at `RETURN`. Angelica changes the noise call inside this method, so do not overwrite or redirect that.

**These must keep the ordinary temperature** (returned value minus the shift). Redirect the call inside each:
- `World.canBlockFreezeBody`, which covers natural freezing and populated chunks. Forge added this method, so its name is not remapped, but the call inside it is.
- `BiomeGenBase.genBiomeTerrain`, which places ice in new terrain.
- `BiomeGenBase.getBiomeGrassColor` and `getBiomeFoliageColor`. Otherwise colours would change patchily as chunks happen to redraw. Section 8 does colour on purpose. These two exist only on the client, so put their redirects in a client mixin.

`SnowMelt` works out `snowy` from `getFloatTemperature`. That must also use the ordinary temperature, or plains would count as always snowy.

`RainHandler`, `World.canSnowAtBody` and everything that asks `func_147478_e` should follow the shift. They need no change.

**Setting the shift**
- The server sets it from the clock each tick. On a client connected to a dedicated server, it comes from the packet.
- In single-player both sides share the one static field. The client must not write it there.
- On a remote client it is 0 outside the overworld.
- Reset it to 0 when the server stops and when the client disconnects, next to `BlizzardView.reset()`.

**Known limit:** on the server, other dimensions that reuse overworld biomes get the shift too. Tell the user.

### Modded biomes

Everything here goes by temperature, rainfall and `BiomeDictionary` type. Never check for biome ids or names. Checked in source: GTNewHorizons Realistic World Gen (default branch) and Biomes O' Plenty `BOP-1.7.10-2.1.x`. Neither overrides the temperature methods used here.

- **RWG:** plains 0.6, temperate forest 0.8 and cold forest 0.5 snow in winter. Its hot plains, hot forest and desert never get rain. Its rivers and oceans carry the `RIVER` and `OCEAN` types.
- **RWG new chunks:** its generator lays snow and ice from its own noise, not from temperature. New temperate chunks made in winter therefore start bare, with no frozen water, and get snow from the weather.
- **BOP:** temperate biomes (0.4 to 0.8) snow in winter. Tundra and Maple Woods (0.2) also snow in late autumn and early spring. Tropics, rainforests, outback and scrubland (1.0 and up) keep their own weather.
- Test one world with each mod. The user's exact versions may differ from the source checked.

**Meltwater:** add `blizzard.melt` `temperateWaterPercent`, default 25, used where the ordinary temperature is 0.15 or more. `waterPercent` stays for snowy biomes. At 100%, plains could be left with up to a block of water.

**Performance:** snow used to be laid only in cold biomes. Now it can cover every chunk near a player.

## 6. Weather

Do this at `Phase.END`, before `Blizzard` ticks. Keep last tick's `rainTime`, `thunderTime`, flags and world time. Handle rain and thunder separately.

**Keep the wait through sleep.** `SnowSeason` already does this in winter with `noteWeather`, `keepWeatherWaits` and `waitAfter`. Move those and `SnowSeasonTest` into `SeasonWeather`, and run them in every season; do not write a second version. The rule: after sleeping, both timers are 0 and both flags are off. If the timer was above 1 on the previous tick:
- if it was dry, set the timer to `max(1, previous - ticks skipped)`
- if it was raining or thundering, leave it at 0 so a new wait is picked. Sleeping still ends a storm.

The world time jump gives the ticks skipped. A natural change counts down through 1, so it is not mistaken for sleep. Only do this in a tick that began with `areAllPlayersAsleep()` true, as now: a command block's `/weather clear` also zeroes both timers mid-tick.

**Change the gaps.** When last tick's timer was 0 or less, the flag is off, and the timer is now positive, vanilla has just picked a dry wait. Multiply it once. Other jumps come from commands, so leave them alone. `Blizzard` sets its own thunder wait after a storm; have it use the same multiplier.

| Season | Rain gap | Thunder gap |
|---|---|---|
| Spring | 0.5 | 1 |
| Summer | 1.6 | 0.4 |
| Autumn | 1 | 1 |
| Winter, 7 real days or longer | 1 | 1 |
| Winter, 30 Minecraft days or shorter | 0.6 | 0.35 |

Between those two lengths, blend winter's values in a straight line by `seasonTicks`.

Simulated blizzards per winter:

| Setup | Blizzards |
|---|---|
| Server, 7 real days | about 28 |
| Single-player, never sleeping | about 6 |
| Single-player, sleeping every night, timers kept | about 4 |
| Same, vanilla timers and gaps | 0 |

## 7. Sea level and drying

Today, rain only raises the sea and nothing but commands lowers it. The user wants rain to stay the driver: **do not pull the sea towards a seasonal level.** Spring is high because it rains more, summer low because it is drier, and a wet spring really does differ from a dry one.

**Rain:** `SeaLevel.onWorldTick` already raises the sea for time spent raining in the overworld. Keep that, with these changes:
- Change the `secondsPerLevel` default from 2160 to **2400**, for a 7-day season, and multiply it by `scale` (section 4). That is about 143 seconds in single-player.
- Add `sea` `rainMaxBlocks`, default **5**. Rain stops raising the sea there. It never lowers a sea that a command set higher, and `maxRiseBlocks` (8) still limits commands.
- In winter, falling snow does not raise the sea.
- `CommandSeaLevel` reports `secondsPerLevel` in two places. Make it report the scaled value.

**Drying:** while it is not raining, day or night, lower the sea by `levels / seasonTicks` each tick. Keep the fraction in `SeaLevel.Data`, like `rainProgress`.

| Season | Levels (1/8 block) dried over a season with no rain at all |
|---|---|
| Spring | 5 |
| Summer | 140 |
| Autumn | 5 |
| Winter | 0 |

- Stop drying at `maxDropBlocks`, and change its default from 2 to **8**. It also limits commands, as it does now.
- Skip drying while `/sealevel rise` is running (`state.changing`). After any `/sealevel` command, rain and drying carry on from the new level.
- Runoff stays as it is. By default it only refills a sea below normal, at most one level an hour, so it can bring the spring peak sooner but not higher. The simulation leaves it out.

**Nights slept through** pass no ticks, which would leave the sea short of rain. When sleeping skips time, count it as part rain and part drying. Use **twice** the share of rain in the ticks since the last sleep, at most all of it, because sleeping cuts storms short. The rest is drying.

Simulated height in blocks from normal (low year / typical / high year, where one year in ten falls outside each end):

| Setup | Spring peak | End of summer | End of autumn |
|---|---|---|---|
| Server, 7 real days | 4.4 / 5.0 / 5.0 | -8.0 / -7.5 / -7.1 | -3.6 / -3.1 / -2.5 |
| Single-player, never sleeping | 2.9 / 4.8 / 5.0 | -8.0 / -7.7 / -5.9 | -4.6 / -3.2 / -1.3 |
| Single-player, sleeping every night | 2.5 / 4.7 / 5.0 | -8.0 / -7.5 / -5.5 | -4.6 / -3.0 / -0.9 |

The sea stays at its end-of-autumn height through winter.

These assume the rain gaps in section 6. With `seasonalWeather` off, spring peaks lower.

- **Existing config files keep their old values.** `secondsPerLevel` 2160 and `maxDropBlocks` 2 stay until changed, including in `run/client/config/seasonalchanges.cfg`, which has both. Tell the user which lines to update; do not overwrite their file.
- **Tell the user:** a late-summer sea this low bares shallow seabed and drains river mouths.
- **Tell the user:** a spring this high floods low coasts. Existing builds less than 5 blocks above the sea can flood each year unless `keepTrappedLakes` protects them behind walls.
- Every change updates all loaded ocean. In single-player that can be every 2 to 3 minutes while it rains and every 4 to 5 through a dry summer. Profile it, and test the full swing of 13 blocks.

**Inland water** dries in clear daytime weather, one level at a time from the top water cell of columns open to the sky. Use the same spread-out picks as `RainSchedule` and a time budget. Put the settings in a new config category, `drying`, with an `enabled` switch. There are three kinds of water.

**Puddles** are less than half a cell deep (1 to 3 units), resting on ground. Ticks of clear daylight per level: spring 48000, summer 6000, autumn 24000, winter never.

**Shallow lakes** are half a cell to one full cell deep (4 to 8 units), resting on ground. The user wants these to dry out completely.
- They dry in summer only, at the deep-water rate below, then as puddles once under 4 units.
- They are **not** counted for refilling. Ordinary rain may fill them again, or may not; the user accepts that.

**Farmland keeps its last unit of water.** `BlockFarmland` counts any block of water material within 4 blocks sideways, at its own height or one above, however little is in it. So never dry the last unit of a cell if there is farmland within 4 blocks sideways at the water's height or one below. Check only when a cell is about to lose its last unit, and treat unloaded blocks as farmland.

**Deep water** has another water cell beneath it. The user wants its full blocks to dry too, so rivers slowly drain through summer.
- It dries in **summer only**. Typical rivers should end summer about `deepSummerBlocks` (default **3**) lower.
- Summer rain puts some back, so dry `levels = deepSummerBlocks * 8 + 0.1 * seasonTicks / raindropIntervalTicks` over the season. That is one level per `0.45 * seasonTicks / levels` ticks of clear daylight: about 12000 in single-player and 73000 on a 7-day server.
- **Rivers keep their bottom block.** In river biomes (`BiomeDictionary.Type.RIVER`), water resting on ground at or below `sea.surfaceY` is riverbed, full or not. It never dries.
- Elsewhere, a lake that has drained to its last block is then a shallow lake, and can dry out.

**Refilling deep water.** Ordinary rain cannot refill rivers in single-player: they would sink further each year.
- Save a count per chunk of the levels its deep water has lost to drying, in the chunk's NBT as `SeaLevel` does for its own data.
- While it rains in spring and autumn, pour those levels back onto deep or riverbed water in the same chunk, one level per column every `seasonTicks / 120` ticks of rain, until the count is 0.
- A normal raindrop landing on such water also lowers the count by one, in any season.
- If the chunk has no such water left, clear the count.
- **In river biomes, only count levels dried at or below the normal surface, `sea.surfaceY`,** and only pour back below it. Otherwise autumn would refill a river to last spring's flood.

**Rivers must still be able to flood.** Nothing here caps a river at its normal height: ordinary rain, runoff and meltwater can still take it over its banks. Above the normal surface, water in the river channel dries as deep water in summer, and thin water on the banks dries as puddles.

Simulated drop in a river, in blocks (one year in ten is below the first number, one in ten above the last). It ignores water running in from the land:

| Setup | End of summer | End of autumn |
|---|---|---|
| Server, 7 real days | 2.1 / 2.6 / 3.3 | 0 / 0 / 0 |
| Server, 21 real days | 1.0 / 1.8 / 2.8 | 0 / 0 / 0 |
| Single-player | 2.6 / 2.9 / 3.1 | 0 / 0.1 / 0.9 |

For all inland drying:
- Skip the sea, anything that drains to it, and chunks without loaded neighbours, as `RainHandler` does.
- Write through `VanillaWaterGrid.setAmount`. **Verify** that nearby water wakes and settles, and that the whole river lowers evenly instead of leaving holes.
- **Verify** a river next to a lowered sea. Its water may already run out into the sea once drying wakes it, which would drain it faster than planned.
- Pause while more water is waiting than `blizzard.melt` `maxWaitingCells`. Drying wakes rivers that used to lie still, so profile a summer beside a large one.
- **Tell the user:** lakes, moats, wells and open pools also dry, and shallow ones can empty for good. Water under a roof is safe, and farmland keeps a thin layer. Floods deeper than a block now shrink too, but some of that water comes back with the autumn rain.

### Freezing

Rivers and lakes freeze over in winter where it is cold enough to snow, and thaw in spring. Only our own code does this, in a new class such as `water.WinterIce`, near players, with a time budget. Add `season` `freezeWater`, default true.

**Which water freezes:** the top water cell of a column open to the sky, if all of these hold:
- it is winter, and the shifted temperature is below 0.15
- the ordinary temperature is 0.15 or more; colder biomes keep vanilla's freezing
- the cell is not falling and has air above it
- it holds 4 units or more, or has water beneath it. Without the second part, a river whose top cell is only partly full would never freeze
- block light is below 10, so torches keep water open, as in vanilla
- it is not the sea and does not drain to it
- it is not within reach of farmland, by the same check as drying. Ice does not water crops

Only the top cell freezes, so deep water stays liquid underneath and one-deep ponds freeze solid.

**Timing:** visit each column every `seasonTicks / 60` ticks, and freeze a cell only if a side neighbour is land or ice. Ice then creeps in from the banks. In spring, or whenever `freezeWater` is off, visit each every `seasonTicks / 10` ticks and thaw it. Leave ice with snow on it until the snow has gone. Thaw our ice in any later season too, for chunks nobody visited in spring.

**Remember the water in the ice's metadata,** which vanilla does not use: `8 + (8 - units)`. Bit 8 marks the ice as ours. Metadata 0 is ice from players or world generation: never thaw it.
- Thawing puts back exactly those units through `VanillaWaterGrid.setAmount`.
- `BlockIce.harvestBlock` and `BlockIce.updateTick` (melting by light) both leave a full block of water. For our ice, make them leave the saved units, with a small mixin.
- **Verify** that the ice drops as normal ice with Silk Touch and looks right with Angelica.

**Sugar cane.** Cane breaks when no block beside its soil is water, and ice does not count. Freezing would destroy the cane on every river bank, and so would summer drying. Add a mixin on `BlockReed.canBlockStay` so that cane already standing on grass, dirt, sand or more cane stays. Leave `canPlaceBlockAt` alone, so planting still needs water. Lily pads are safe from freezing, as they are not air, but drop off when drying lowers their water, as they do now.

**Tell the user:** open pools, moats and fountains freeze unless lit or roofed. Boats and pumps stop working on frozen rivers. Mobs and players can walk across.

## 8. Colours

The user chose **tint only**: no new or swapped leaf textures. Mockup: `ClaudeReferences\SeasonalChanges-Mockups\leaves\index.html`, winter option 2.

Subscribe to Forge's `BiomeEvent.GetGrassColor` and `GetFoliageColor` on the client and blend `newColor` towards the season's colour. No mixin is needed for most biomes.

| | Spring | Summer | Autumn | Winter |
|---|---|---|---|---|
| Grass | brighter green | unchanged | gold `#a8963f` | dull `#7d8f5a` |
| Leaves | brighter green | unchanged | orange `#d0702a` | faded grey-green `#8a9474` |

- Leave hot, dry biomes and jungle unchanged. Swamp and mesa override the colour methods and never fire these events; leave them too. **So do about half of BOP's biome classes (52 of 100)** and RWG's hot plains and hot forest: they keep their own colours all year. BOP's own fixed-colour leaves do not change either. Tell the user.
- Spruce and birch use fixed colours in `BlockOldLeaf.colorMultiplier`. Leave spruce. Tint birch with a small client mixin: gold `#e0b030` in autumn, and the same spring and winter colours as other leaves.
- Change in 6 steps per season, not continuously. At each step, queue the loaded chunks nearest first and call `markBlockRangeForRenderUpdate` on a few each tick.
- With `seasonalColours` off, the handlers and the birch mixin change nothing. Falling leaves have their own setting and still fall, in the leaves' ordinary colour. When the setting changes in game, redraw the loaded chunks through the same queue.
- Handlers may be called with no world loaded, and from Angelica's threads.
- Test with Angelica on and off, and with its biome blending at 0 and at the default.

### Falling leaves

Particles only: leaf blocks stay, and nothing lands or piles up. The mockup's autumn picture shows the idea.

- Each client tick in the overworld, try a few random spots within 16 blocks of the player. Where a leaf block has air below it, start a leaf just under it. Never load chunks. Stop while the game is paused.
- Only leaves that turn colour in autumn drop them: not spruce, jungle or acacia, and not in the biomes left unchanged above.
- Fade in through early autumn, peak in mid-autumn, fade out by the end of late autumn. None in other seasons.
- Colour each leaf from the block's `colorMultiplier`, darkened a little at random, so it matches its tree. Do not use a fixed orange.
- `LeafFX` follows `PowderFX`: extend `EntityFX` and use the vanilla particle sheet. Fall about 0.04 blocks a tick with a slow sideways sway, for up to 200 ticks. Fade over the last 20, or on touching ground or water.
- Vanilla allows 4000 particles at once, shared with the blizzard's snowflakes. Keep to `fallingLeaves`, halve it with particles set to Decreased, and show none on Minimal.
- Numbers are starting points. Tune them in game.

## 9. Sync, message and command

- `SeasonMessage`: position and temperature shift. Use the shared channel with the next free id, **5**, registered in `Blizzard.registerPackets`.
- Send it on login, respawn and dimension change, when the season changes, after `/season set`, and every 1200 ticks. Other dimensions get a shift of 0.
- Show the season's name for about 4 seconds when it changes, not on login. 1.7.10 has no title command, so draw it as `BlizzardClient` draws the cold meter. Add `seasonalColours`, `showMessage` and `fallingLeaves` to `ConfigScreen`.
- `/season`: season, part, percent, time left in the right unit, and the temperature shift.
- `/season set <spring|summer|autumn|winter> [early|mid|late]`: permission level 2. `/season` alone is open to everyone.
- Setting a season other than winter ends any blizzard, as leaving winter already does.
- Change `/blizzard start`'s refusal to point to `/season set winter`.
- Put the usage text in `en_US.lang`, like the other commands.

## 10. Phases

1. **Clock:** sections 3, 4 and 9 without the message on screen. Existing snow, melt and blizzards follow the clock. The temporary winter setting is gone.
2. **Weather:** section 6. It comes early because single-player winters need it.
3. **Temperature:** section 5.
4. **Water:** section 7 without freezing, but with the sugar cane mixin.
5. **Ice:** the freezing part of section 7.
6. **Looks:** section 8, including falling leaves, and the message.

After each phase, run the unit tests and the build, list the files changed, say what was not tested in game, and wait for the user.

## 11. Tests

Unit tests for `SeasonMath`:
- 30 days of 24000 ticks, and 7 days of running time, each move the position by exactly one season, within rounding.
- A sleep jump counts. With `doDaylightCycle` off, each tick still counts as one. A backward world time jump adds nothing, and no jump adds more than a day. On a server, the first tick after a start adds nothing, and one tick never adds more than 60 seconds.
- The year wraps from late winter to early spring.
- Build-up is 0 at the start of winter, 1 at its end, and 0 after the thaw, without a jump between winter and spring.
- The scale is 1 for 7 real days, 2 for 14, 3 for 21, and about 0.06 for 30 Minecraft days. Melt intervals never go above their configured value or below 1200 ticks.
- Simulated seas have about the same peak and low at 7, 14 and 21 real days.
- Snow at y 64: forest and plains at midwinter, not at midsummer; Ice Plains always; desert never; a 0.9 jungle never.
- The sea rises only while raining, not in winter, and stops at 5 blocks. It dries at each season's rate and stops at 8 below normal. A slept night counts twice the recent share of rain, never more than the whole night, and the rest as drying.
- Deep water and shallow lakes dry only in summer. A riverbed cell never dries. A one-deep lake dries out completely, but the last unit within farmland's reach stays. The chunk's count goes up with drying, down with rain, and never below 0.
- A river dried from above its normal surface refills only to that surface, and rain can still raise it higher.
- Ice metadata gives back the same units for 1 to 8, and 0 is never taken for ours.
- Sleep keeps a dry wait and ends a storm. A natural change is not taken for sleep. A gap is multiplied once.

In game:
- `/season set winter mid`: snow falls on plains, rivers and lakes freeze from the banks, the sea does not, and new chunks have no frozen ocean.
- Freeze a river with sugar cane, a lit pool, a farm channel and some player-placed ice, then `/season set spring`. The cane stands, the pool and channel never froze, the river returns to its old level, and the placed ice stays.
- Then `/season set spring`: the snow thaws without flooding plains.
- Sleep through several nights in single-player: rain still comes.
- Set `singlePlayerDays=1` and watch a whole year. Restart midway; the season carries on.
- Play or speed through a spring: the sea climbs during rain only, and a coastal wall still keeps water out.
- On a dedicated server, note `/season`, stop it, wait, and restart: the season carries on from where it stopped.
- `/season set autumn mid` in a forest: leaves drift down in their tree's colour, none fall from spruce, and `fallingLeaves` 0 stops them.
- Turn `seasonalColours` off and on in mid-autumn: grass, oak and birch go back to their ordinary colours and then return, without a restart.
- `/season set summer early` beside a river, with `singlePlayerDays=1`: it drops evenly, keeps at least a block, and refills in autumn. A one-deep pond dries out. A farm channel thins to one unit and the farmland stays wet.
- `/season set spring mid` in heavy rain beside an inland river, and beside one near the coast with the sea at +5: note how far each floods.
- With RWG, then with BOP: `/season set winter mid`. Temperate biomes snow, jungle and tropics rain, and the thaw works.
- Leave a winter world and open a new one: it does not start cold.
- Dedicated server starts without client class errors.
- Spark profile of a winter storm and of the thaw, both in plains.
