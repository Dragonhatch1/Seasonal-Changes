package com.seasonalchanges;

import java.io.File;

import net.minecraftforge.common.config.Configuration;
import net.minecraftforge.common.config.Property;

public final class Config {

    public static boolean rainEnabled = true;
    public static int rainRaindropIntervalTicks = 24000;
    public static boolean rainLimitByLoadedChunks = false;
    public static int rainPlayerRadiusChunks = 0;
    public static int waterBudgetMillis = 5;
    public static int waterMaxChangesPerTick = 2000;
    public static int waterTicksPerStep = 1;
    public static int waterNearPlayerChunks = 4;
    public static int waterMaxChangesPerChunk = 56;
    public static boolean waterSkipLightCheck = true;
    public static boolean waterDroplets = true;
    public static boolean seaEnabled = true;
    public static int seaSecondsPerLevel = 2160;
    public static int seaMaxRiseBlocks = 8;
    public static int seaMaxDropBlocks = 2;
    public static boolean seaKeepTrappedLakes = true;
    public static int seaRiverMouthBlocks = 8;
    public static int seaRunoffUnitsPerLevel = 100000;
    public static int seaRunoffSecondsPerLevel = 3600;
    public static int seaRunoffMaxBlocks = 0;
    public static int seaSurfaceY = 62;
    public static int seaCatchUpMillis = 3;

    public static boolean blizzardEnabled = true;
    public static int blizzardMinPeakSeconds = 300;
    public static int blizzardMaxPeakSeconds = 1200;
    public static int blizzardBuildSeconds = 45;
    public static int blizzardFadeSeconds = 60;

    public static int blizzardFogDistance = 16;

    /** Uses the time below for every blizzard instead of a rolled one. */
    public static boolean blizzardOverrideLayerInterval = false;
    public static int blizzardOverrideLayerIntervalTicks = 3600;
    public static int blizzardSnowRadiusChunks = 6;
    public static int blizzardMaxLayers = 8;
    public static int blizzardMaxDriftLayers = 16;
    public static int blizzardSnowBudgetMillis = 2;

    /** Client only: most of the mod's snowflakes in the air at once. 4000 is all vanilla allows. */
    public static int blizzardSnowflakes = 4000;

    public static boolean blizzardColdEnabled = true;
    public static boolean blizzardColdDamage = true;
    public static int blizzardSecondsToFreeze = 90;

    public static boolean seasonWinter = false;
    public static int seasonWinterLayerIntervalTicks = 250000;
    public static int seasonWinterLengthMinecraftDays = 30;
    public static int seasonWinterLengthRealDays = 7;
    public static int seasonThawHours = 48;
    public static boolean blizzardMeltEnabled = true;
    public static int blizzardMeltIntervalTicks = 24000;
    public static int blizzardMeltWinterIntervalTicks = 72000;
    public static int blizzardMeltSummerIntervalTicks = 12000;
    public static int blizzardMeltWaterPercent = 100;
    public static int blizzardMeltMaxWaitingCells = 2000;

    public static boolean avalancheEnabled = true;
    public static int avalancheNaturalChancePercent = 2;
    public static int avalanchePlayerChancePercent = 8;
    public static int avalancheNoiseChancePercent = 8;
    /** Client only: whether a player's noise is shown, and whether as the bar rather than the ripples. */
    public static boolean avalancheShowNoise = true;
    public static boolean avalancheNoiseBar = false;
    public static boolean avalancheExplosions = true;
    public static int avalancheWarningTicks = 30;
    public static int avalancheMinReleaseColumns = 12;
    public static int avalancheMaxReleaseColumns = 1500;
    public static int avalancheMaxMass = 30000;
    public static int avalancheMaxDebrisLayers = 48;
    public static int avalancheGatherSeconds = 6;
    public static int avalanchePatchChancePercent = 15;
    public static int avalanchePatchMaxLayers = 4;
    public static int avalancheBudgetMillis = 10;
    public static boolean avalancheDamage = true;
    public static int avalancheBuriedSecondsToFreeze = 30;

    private static final String NOISE_RIPPLES = "ripples";
    private static final String NOISE_BAR = "bar";

    private static Configuration configuration;

    private Config() {}

    public static void synchronizeConfiguration(File configFile) {
        configuration = new Configuration(configFile);

        waterBudgetMillis = configuration.getInt(
            "budgetMillis",
            "water",
            waterBudgetMillis,
            1,
            40,
            "Cellular engine: most milliseconds per tick spent moving water, in each dimension. A tick has 50.");
        waterMaxChangesPerTick = configuration.getInt(
            "maxChangesPerTick",
            "water",
            waterMaxChangesPerTick,
            16,
            100000,
            "Cellular engine: water stops for the tick after about this many block changes. Lower it if the game stutters while water flows.");
        waterTicksPerStep = configuration.getInt(
            "ticksPerStep",
            "water",
            waterTicksPerStep,
            1,
            100,
            "Cellular engine: fewest ticks between water steps. 1 is as fast as possible; vanilla water uses 5.");
        waterNearPlayerChunks = configuration.getInt(
            "nearPlayerChunks",
            "water",
            waterNearPlayerChunks,
            0,
            32,
            "Cellular engine: water within this many chunks of a player moves first and takes its own steps, so it does not wait for water far away. Water farther out keeps at least a fifth of each tick's limits. 0 treats all water alike.");
        waterMaxChangesPerChunk = configuration.getInt(
            "maxChangesPerChunk",
            "water",
            waterMaxChangesPerChunk,
            8,
            100000,
            "Cellular engine: water in one chunk stops for the tick after about this many block changes, and other chunks go on. Kept below Forge's clumpingThreshold (forge.cfg), past which the server resends whole chunk sections instead of the changed blocks.");
        waterSkipLightCheck = configuration.getBoolean(
            "skipLightCheck",
            "water",
            waterSkipLightCheck,
            "Cellular engine: when water and air swap and let the same light through, write the chunk directly and skip the light check, which cannot change anything. Turn off if a mod that watches World.setBlock misses water changes.");

        waterDroplets = configuration.getBoolean(
            "droplets",
            "water",
            waterDroplets,
            "Shows droplets where thin water moves several blocks in one go, within 16 blocks of a player. Particles only: no block updates or chunk redraws.");

        rainEnabled = configuration.getBoolean(
            "enabled",
            "rain",
            rainEnabled,
            "Whether rain adds water to the world. When off, rain and runoff also leave the sea level where it is; /sealevel still changes it.");
        rainRaindropIntervalTicks = configuration.getInt(
            "raindropIntervalTicks",
            "rain",
            rainRaindropIntervalTicks,
            1,
            1728000,
            "Raindrop interval: ticks of rain between raindrops in a chunk. One raindrop adds one water level (1/8 of a block) to every column of the chunk open to the sky, spread evenly over the interval. Exact for every chunk, however many are loaded. 20 ticks = 1 second; 24000 = 20 minutes. Lower is faster.");
        rainLimitByLoadedChunks = configuration.getBoolean(
            "limitByLoadedChunks",
            "rain",
            rainLimitByLoadedChunks,
            "Safety cap. When on, the raindrop interval stretches if so many chunks are loaded that rain would add more than about 60 blocks of water per second, so the real interval can be longer than raindropIntervalTicks. Leave off for exact intervals.");
        rainPlayerRadiusChunks = configuration.getInt(
            "playerRadiusChunks",
            "rain",
            rainPlayerRadiusChunks,
            0,
            64,
            "Rain only falls on chunks within this many chunks of a player. Saves server time on loaded chunks nobody can see; those chunks get no raindrops while out of range, so they fill less than the interval says. 0 rains on every loaded chunk.");

        seaEnabled = configuration.getBoolean(
            "enabled",
            "sea",
            seaEnabled,
            "Whether the overworld has one shared sea level that rain raises.");
        seaSecondsPerLevel = configuration.getInt(
            "secondsPerLevel",
            "sea",
            seaSecondsPerLevel,
            1,
            864000,
            "Seconds of rain it takes to raise the sea by one water level (1/8 of a block), wherever players are.");
        seaMaxRiseBlocks = configuration.getInt(
            "maxRiseBlocks",
            "sea",
            seaMaxRiseBlocks,
            0,
            64,
            "Highest the sea can rise, in blocks above normal.");
        seaMaxDropBlocks = configuration.getInt(
            "maxDropBlocks",
            "sea",
            seaMaxDropBlocks,
            0,
            63,
            "Lowest the sea can fall, in blocks below normal. A lower sea uncovers shallows and drains river mouths. The sea never falls past the bottom of the world.");
        seaKeepTrappedLakes = configuration.getBoolean(
            "keepTrappedLakes",
            "sea",
            seaKeepTrappedLakes,
            "Let rims and walls higher than the sea keep it apart from what they enclose. When the sea drops, the water inside stays as a lake that rain can fill. When it rises, the ground inside stays dry. Each chunk is checked over the three by three chunks around it, and again after a player builds nearby, so only enclosures up to 17 blocks wide count wherever they stand.");
        seaRiverMouthBlocks = configuration.getInt(
            "riverMouthBlocks",
            "sea",
            seaRiverMouthBlocks,
            0,
            16,
            "How far up a river, in blocks from the nearest ocean or beach, its water follows the sea level. 0 leaves rivers alone. Chunks already checked keep their old reach.");
        seaRunoffUnitsPerLevel = configuration.getInt(
            "runoffUnitsPerLevel",
            "sea",
            seaRunoffUnitsPerLevel,
            0,
            1000000,
            "Water running into the sea that raises it by one water level, counted in levels (8 to a block). Lower refills faster. 0 turns this off.");
        seaRunoffSecondsPerLevel = configuration.getInt(
            "runoffSecondsPerLevel",
            "sea",
            seaRunoffSecondsPerLevel,
            1,
            86400,
            "Fewest seconds between rises from runoff, however much water arrives. Each rise updates every loaded ocean, so keep this high enough to stay smooth.");
        seaRunoffMaxBlocks = configuration.getInt(
            "runoffMaxBlocks",
            "sea",
            seaRunoffMaxBlocks,
            0,
            64,
            "Highest runoff alone can raise the sea, in blocks above normal. 0 only refills a lowered sea. maxRiseBlocks still limits it.");
        seaSurfaceY = configuration.getInt(
            "surfaceY",
            "sea",
            seaSurfaceY,
            1,
            250,
            "Y of the top block of normal ocean water. 62 in vanilla world generation.");
        seaCatchUpMillis = configuration.getInt(
            "catchUpMillis",
            "sea",
            seaCatchUpMillis,
            1,
            40,
            "Most milliseconds per tick spent bringing loaded oceans to a changed sea level.");

        blizzardEnabled = configuration
            .getBoolean("enabled", "blizzard", blizzardEnabled, "Whether blizzards happen in the overworld.");
        blizzardMinPeakSeconds = configuration.getInt(
            "minPeakSeconds",
            "blizzard",
            blizzardMinPeakSeconds,
            1,
            86400,
            "Shortest time a blizzard stays at full strength, in seconds.");
        blizzardMaxPeakSeconds = configuration.getInt(
            "maxPeakSeconds",
            "blizzard",
            blizzardMaxPeakSeconds,
            1,
            86400,
            "Longest time a blizzard stays at full strength, in seconds. Below minPeakSeconds, minPeakSeconds is used. Between the two, longer blizzards have weaker wind and slower snow.");
        blizzardBuildSeconds = configuration.getInt(
            "buildSeconds",
            "blizzard",
            blizzardBuildSeconds,
            1,
            3600,
            "Seconds a blizzard takes to build to full strength.");
        blizzardFadeSeconds = configuration
            .getInt("fadeSeconds", "blizzard", blizzardFadeSeconds, 1, 3600, "Seconds a blizzard takes to die away.");

        blizzardFogDistance = configuration.getInt(
            "fogDistance",
            "blizzard",
            blizzardFogDistance,
            4,
            256,
            "How far you can see in the open at the height of a blizzard, in blocks. Set on each player's own computer.");

        blizzardSnowRadiusChunks = configuration.getInt(
            "radiusChunks",
            "blizzard.snow",
            blizzardSnowRadiusChunks,
            0,
            32,
            "Snow builds up and melts within this many chunks of a player. The cost grows with the square of this. 0 covers every loaded chunk.");
        blizzardMaxLayers = configuration.getInt(
            "maxLayers",
            "blizzard.snow",
            blizzardMaxLayers,
            1,
            160,
            "Most snow layers on open ground. 8 layers are one block, so 160 is 20 blocks.");
        blizzardMaxDriftLayers = configuration.getInt(
            "maxDriftLayers",
            "blizzard.snow",
            blizzardMaxDriftLayers,
            1,
            160,
            "Most snow layers where a drift piles against or behind something. 160 is 20 blocks.");
        blizzardSnowBudgetMillis = configuration.getInt(
            "budgetMillis",
            "blizzard.snow",
            blizzardSnowBudgetMillis,
            1,
            40,
            "Most milliseconds per tick spent laying snow. A tick has 50.");

        blizzardSnowflakes = Math.max(0, Math.min(4000, snowflakesProperty().getInt()));
        readLayerOverride();

        blizzardColdEnabled = configuration
            .getBoolean("enabled", "blizzard.cold", blizzardColdEnabled, "Whether players grow cold in a blizzard.");
        blizzardColdDamage = configuration.getBoolean(
            "damage",
            "blizzard.cold",
            blizzardColdDamage,
            "Whether a frozen player takes damage. Never on Peaceful.");
        blizzardSecondsToFreeze = configuration.getInt(
            "secondsToFreeze",
            "blizzard.cold",
            blizzardSecondsToFreeze,
            5,
            3600,
            "Seconds in the open, at full strength and without armour, until a player is frozen.");

        seasonWinter = configuration.getBoolean(
            "winter",
            "season",
            seasonWinter,
            "PLACEHOLDER until the mod has seasons: whether it is winter. In winter thunderstorms come as blizzards, snow does not melt, and ordinary snowfall slowly piles up. Otherwise there are no blizzards, and the snow built up over winter thaws away.");
        seasonWinterLayerIntervalTicks = configuration.getInt(
            "winterLayerIntervalTicks",
            "season",
            seasonWinterLayerIntervalTicks,
            1,
            1728000,
            "Ticks of ordinary winter snowfall between picks of each column, each pick adding a layer (two in a drift). 20 ticks = 1 second. This is for a winter of 7 real days and a layer cap of 8: it is scaled automatically to the winter length below and blizzard.snow maxLayers, so changing those needs no change here. The scaled time is never less than 1200.");

        seasonWinterLengthMinecraftDays = configuration.getInt(
            "singleplayerWinterLengthDays",
            "season",
            seasonWinterLengthMinecraftDays,
            1,
            10000,
            "Single player and LAN worlds: how long winter is, in Minecraft days (20 minutes each). Sleeping passes days too.");
        seasonWinterLengthRealDays = configuration.getInt(
            "serverWinterLengthDays",
            "season",
            seasonWinterLengthRealDays,
            1,
            365,
            "Dedicated servers: how long winter is, in real life days of the server running.");
        seasonThawHours = configuration.getInt(
            "thawHours",
            "season",
            seasonThawHours,
            1,
            10000,
            "Hours of server running time after winter for that depth to fall back again.");

        blizzardMeltEnabled = configuration.getBoolean(
            "enabled",
            "blizzard.melt",
            blizzardMeltEnabled,
            "Whether snow melts. In winter it only settles, down to a depth that rises as winter goes on, and leaves no water.");
        blizzardMeltIntervalTicks = configuration.getInt(
            "intervalTicks",
            "blizzard.melt",
            blizzardMeltIntervalTicks,
            1,
            1728000,
            "Ticks of melting weather it takes a column to lose a layer of snow in spring, while winter's snow thaws. 20 ticks = 1 second.");
        blizzardMeltWinterIntervalTicks = configuration.getInt(
            "winterIntervalTicks",
            "blizzard.melt",
            blizzardMeltWinterIntervalTicks,
            1,
            1728000,
            "The same, in winter.");
        blizzardMeltSummerIntervalTicks = configuration.getInt(
            "summerIntervalTicks",
            "blizzard.melt",
            blizzardMeltSummerIntervalTicks,
            1,
            1728000,
            "The same, once the thaw is over.");
        blizzardMeltWaterPercent = configuration.getInt(
            "waterPercent",
            "blizzard.melt",
            blizzardMeltWaterPercent,
            0,
            100,
            "Water left by melted snow, as a percentage of its depth. 0 just removes the snow.");
        blizzardMeltMaxWaitingCells = configuration.getInt(
            "maxWaitingCells",
            "blizzard.melt",
            blizzardMeltMaxWaitingCells,
            0,
            1000000,
            "Melting pauses while more than this many water cells are waiting to move within blizzard.snow radiusChunks of a player, or anywhere loaded if that is 0.");

        readAvalanche();

        if (configuration.hasChanged()) {
            configuration.save();
        }
    }

    private static void readAvalanche() {
        avalancheEnabled = configuration.getBoolean(
            "enabled",
            "avalanche",
            avalancheEnabled,
            "Whether deep snow on steep ground can slide, in the overworld.");
        avalancheNaturalChancePercent = configuration.getInt(
            "naturalChancePercent",
            "avalanche",
            avalancheNaturalChancePercent,
            0,
            100,
            "Chance that a very unstable slope found near a player during a blizzard lets go by itself.");
        avalanchePlayerChancePercent = configuration.getInt(
            "playerChancePercent",
            "avalanche",
            avalanchePlayerChancePercent,
            0,
            100,
            "Chance that a player walking or digging on a fully unstable slope sets it off, each time it is checked.");
        avalancheNoiseChancePercent = configuration.getInt(
            "noiseChancePercent",
            "avalanche",
            avalancheNoiseChancePercent,
            0,
            100,
            "Chance that a player at the loudest sets off a fully unstable slope above them, each half second. 0 turns noise off altogether.");
        readNoiseDisplay();
        avalancheExplosions = configuration
            .getBoolean("explosions", "avalanche", avalancheExplosions, "Whether explosions set off avalanches.");
        avalancheWarningTicks = configuration.getInt(
            "warningTicks",
            "avalanche",
            avalancheWarningTicks,
            0,
            200,
            "Ticks between the warning crack and the slope letting go. 20 ticks = 1 second.");
        avalancheMinReleaseColumns = configuration.getInt(
            "minReleaseColumns",
            "avalanche",
            avalancheMinReleaseColumns,
            1,
            4000,
            "Fewest columns of unstable snow that can slide. Smaller patches only crack. Above maxReleaseColumns, nothing slides.");
        avalancheMaxReleaseColumns = configuration.getInt(
            "maxReleaseColumns",
            "avalanche",
            avalancheMaxReleaseColumns,
            30,
            4000,
            "Most columns of a slope that let go at once.");
        avalancheMaxMass = configuration
            .getInt("maxMass", "avalanche", avalancheMaxMass, 100, 100000, "Most snow layers one avalanche picks up.");
        avalancheMaxDebrisLayers = configuration.getInt(
            "maxDebrisLayers",
            "avalanche",
            avalancheMaxDebrisLayers,
            8,
            160,
            "Most snow layers an avalanche adds to one column, on top of the snow already there. 8 layers are one block.");
        avalancheGatherSeconds = configuration.getInt(
            "gatherSeconds",
            "avalanche",
            avalancheGatherSeconds,
            0,
            40,
            "Seconds an avalanche picks snow up for, at full speed. After that it drops patches of it on the way down.");
        avalanchePatchChancePercent = configuration.getInt(
            "patchChancePercent",
            "avalanche",
            avalanchePatchChancePercent,
            0,
            100,
            "Once an avalanche has stopped gathering, the chance that each moving column leaves a patch in a step. 0 leaves none.");
        avalanchePatchMaxLayers = configuration
            .getInt("patchMaxLayers", "avalanche", avalanchePatchMaxLayers, 1, 8, "Most snow layers in one patch.");
        avalancheBudgetMillis = configuration.getInt(
            "budgetMillis",
            "avalanche",
            avalancheBudgetMillis,
            1,
            40,
            "Most milliseconds per tick spent moving avalanches. A tick has 50.");
        avalancheDamage = configuration
            .getBoolean("damage", "avalanche", avalancheDamage, "Whether avalanches hurt. Never on Peaceful.");
        avalancheBuriedSecondsToFreeze = configuration.getInt(
            "buriedSecondsToFreeze",
            "avalanche",
            avalancheBuriedSecondsToFreeze,
            5,
            3600,
            "Seconds buried in snow, without armour, until a player is frozen.");
    }

    /** The snowflake setting itself, for the in-game settings screen. */
    public static Property snowflakesProperty() {
        Property property = configuration.get(
            "blizzard",
            "snowflakes",
            4000,
            "Most blizzard snowflakes in the air at once, in open sky with particles set to All. 0 turns them off. Set on each player's own computer.",
            0,
            4000);
        property.setLanguageKey("seasonalchanges.config.snowflakes");
        return property;
    }

    public static Property layerOverrideProperty() {
        Property property = configuration.get(
            "blizzard.snow",
            "overrideLayerInterval",
            false,
            "Use overrideLayerIntervalTicks for every blizzard instead of 1000 to 5000 by wind speed. For slower computers. On a server, its setting applies.");
        property.setLanguageKey("seasonalchanges.config.overrideLayerInterval");
        return property;
    }

    public static Property layerOverrideTicksProperty() {
        Property property = configuration.get(
            "blizzard.snow",
            "overrideLayerIntervalTicks",
            3600,
            "Ticks of full blizzard between snow layers while the override is on. 20 ticks = 1 second. Higher is slower and easier on the computer.",
            100,
            12000);
        property.setLanguageKey("seasonalchanges.config.overrideLayerIntervalTicks");
        return property;
    }

    public static Property showNoiseProperty() {
        Property property = configuration.get(
            "avalanche",
            "showNoise",
            true,
            "Whether the noise you make near snow is shown on screen. Avalanches hear it either way. Set on each player's own computer.");
        property.setLanguageKey("seasonalchanges.config.showNoise");
        return property;
    }

    public static Property noiseStyleProperty() {
        Property property = configuration.get(
            "avalanche",
            "noiseStyle",
            NOISE_RIPPLES,
            "How noise is shown: ripples (either side of the crosshair) or bar (beside the hotbar). Set on each player's own computer.",
            new String[] { NOISE_RIPPLES, NOISE_BAR });
        property.setLanguageKey("seasonalchanges.config.noiseStyle");
        return property;
    }

    private static void readNoiseDisplay() {
        avalancheShowNoise = showNoiseProperty().getBoolean();
        // Anything unknown is taken as the ripples.
        avalancheNoiseBar = NOISE_BAR.equalsIgnoreCase(
            noiseStyleProperty().getString()
                .trim());
    }

    private static void readLayerOverride() {
        blizzardOverrideLayerInterval = layerOverrideProperty().getBoolean();
        blizzardOverrideLayerIntervalTicks = Math.max(100, Math.min(12000, layerOverrideTicksProperty().getInt()));
    }

    /** Takes up what the settings screen changed, and saves it. */
    public static void applyClientSettings() {
        blizzardSnowflakes = Math.max(0, Math.min(4000, snowflakesProperty().getInt()));
        readLayerOverride();
        readNoiseDisplay();
        if (configuration.hasChanged()) {
            configuration.save();
        }
    }
}
