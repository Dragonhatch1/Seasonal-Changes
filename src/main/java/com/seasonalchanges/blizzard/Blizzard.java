package com.seasonalchanges.blizzard;

import java.util.Random;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.WorldSavedData;
import net.minecraft.world.WorldServer;
import net.minecraft.world.storage.WorldInfo;

import com.seasonalchanges.Config;
import com.seasonalchanges.Season;
import com.seasonalchanges.avalanche.AvalancheMessage;
import com.seasonalchanges.avalanche.CarriedMessage;
import com.seasonalchanges.avalanche.NoiseMessage;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;

/**
 * One blizzard for the whole overworld. In winter it takes the place of every thunderstorm, keeps the weather on while
 * it lasts, ends early if the weather is cleared, and tells clients how strong it is.
 */
public class Blizzard {

    private static final String DATA_NAME = "seasonalchangesBlizzard";
    private static final int TICKS_PER_SECOND = 20;
    private static final int SYNC_TICKS = 100;
    /** Most the wind turns in one tick, in radians. */
    private static final double WIND_TURN = 0.005;
    static final float MIN_WIND_SPEED = 1;
    static final float MAX_WIND_SPEED = 8;
    static final int MIN_LAYER_TICKS = 1000;
    static final int MAX_LAYER_TICKS = 5000;

    private static SimpleNetworkWrapper network;

    static final SnowFall SNOW = new SnowFall();

    /** The storm, saved with the world. */
    public static final class Data extends WorldSavedData {

        final BlizzardCycle cycle = new BlizzardCycle(
            Config.blizzardBuildSeconds * TICKS_PER_SECOND,
            Config.blizzardFadeSeconds * TICKS_PER_SECOND);
        /** Direction the wind blows towards, in radians: 0 is east (+x), a quarter turn is south (+z). */
        double windAngle;
        /** How hard this storm's wind pushes, rolled when it starts: the longer the storm, the gentler. */
        float windSpeed = MIN_WIND_SPEED;
        /** How often this storm lays snow, which follows from its wind. See {@link #layerTicks}. */
        int rolledLayerTicks = MAX_LAYER_TICKS;

        /** Ticks of melting weather so far, which snowmelt is timed by. See {@link SnowMelt}. */
        long meltTicks;
        /** How far winter's snow has built up, from 0 to 1. See {@link SnowDepth#floor}. */
        double snowBuildup;
        /** The time of day clock when the build-up was last moved on, or -1 before the first time. */
        long seasonTime = -1;
        /** Time gone by this winter on a world where sleeping skips it, and how much of that was really played. */
        long winterPassed;
        long winterPlayed;
        /** The share of it played, brought up to date once a day. Ordinary snow is quickened by it. */
        double playedShare = 1;

        /** Ticks between snow layers on a column: the rolled time, unless the config overrides it. */
        int layerTicks() {
            return Config.blizzardOverrideLayerInterval ? Config.blizzardOverrideLayerIntervalTicks : rolledLayerTicks;
        }

        public Data(String name) {
            super(name);
        }

        @Override
        public void readFromNBT(NBTTagCompound tag) {
            BlizzardCycle.Phase[] phases = BlizzardCycle.Phase.values();
            int phase = tag.getInteger("phase");
            cycle.restore(
                phase >= 0 && phase < phases.length ? phases[phase] : BlizzardCycle.Phase.IDLE,
                tag.getInteger("ticksLeft"),
                tag.getInteger("peakTicks"));
            windAngle = tag.getDouble("windAngle");
            // A storm saved before speeds were rolled has none, and reads as the slowest.
            windSpeed = Math.max(MIN_WIND_SPEED, Math.min(MAX_WIND_SPEED, tag.getFloat("windSpeed")));
            // Likewise for snow, with the gentlest time.
            int ticks = tag.getInteger("layerTicks");
            rolledLayerTicks = ticks >= MIN_LAYER_TICKS && ticks <= MAX_LAYER_TICKS ? ticks : MAX_LAYER_TICKS;
            meltTicks = tag.getLong("meltTicks");
            snowBuildup = tag.getDouble("snowBuildup");
            seasonTime = tag.hasKey("seasonTime") ? tag.getLong("seasonTime") : -1;
            winterPassed = tag.getLong("winterPassed");
            winterPlayed = tag.getLong("winterPlayed");
            // Worlds saved before it had a lower limit may hold less.
            playedShare = tag.hasKey("playedShare")
                ? Math.max(SnowDepth.MIN_PLAYED_SHARE, Math.min(1, tag.getDouble("playedShare")))
                : 1;
        }

        @Override
        public void writeToNBT(NBTTagCompound tag) {
            tag.setInteger(
                "phase",
                cycle.phase()
                    .ordinal());
            tag.setInteger("ticksLeft", cycle.ticksLeft());
            tag.setInteger("peakTicks", cycle.peakTicks());
            tag.setDouble("windAngle", windAngle);
            tag.setFloat("windSpeed", windSpeed);
            tag.setInteger("layerTicks", rolledLayerTicks);
            tag.setLong("meltTicks", meltTicks);
            tag.setDouble("snowBuildup", snowBuildup);
            tag.setLong("seasonTime", seasonTime);
            tag.setLong("winterPassed", winterPassed);
            tag.setLong("winterPlayed", winterPlayed);
            tag.setDouble("playedShare", playedShare);
        }
    }

    /** Sets up the packet. Both sides need it: the server to send, the client to receive. */
    public static void registerPackets() {
        network = NetworkRegistry.INSTANCE.newSimpleChannel("seasonalchanges");
        network.registerMessage(BlizzardMessage.Handler.class, BlizzardMessage.class, 0, Side.CLIENT);
        network.registerMessage(ColdMessage.Handler.class, ColdMessage.class, 1, Side.CLIENT);
        network.registerMessage(CarriedMessage.Handler.class, CarriedMessage.class, 2, Side.CLIENT);
        network.registerMessage(AvalancheMessage.Handler.class, AvalancheMessage.class, 3, Side.CLIENT);
        network.registerMessage(NoiseMessage.Handler.class, NoiseMessage.class, 4, Side.CLIENT);
    }

    /**
     * How strong the blizzard is here, from 0 to 1. Every effect asks this. It is the same all over the overworld for
     * now; x and z are there for a storm that moves.
     */
    public static float intensityAt(World world, int x, int z) {
        if (world.provider.dimensionId != 0) return 0;
        if (world.isRemote) return BlizzardView.intensity;
        return data(world).cycle.intensity();
    }

    static Data data(World world) {
        Data data = (Data) world.perWorldStorage.loadData(Data.class, DATA_NAME);
        if (data == null) {
            data = new Data(DATA_NAME);
            world.perWorldStorage.setData(DATA_NAME, data);
        }
        return data;
    }

    /**
     * Starts a storm that holds at full strength for this many seconds, or a random time from the config for 0. For a
     * new storm, a wind speed of 0 rolls one to suit that length, and a layer time of 0 follows from the speed (see
     * {@link StormRoll}). For a storm under way, 0 leaves either as it is.
     */
    static void start(World world, int peakSeconds, float windSpeed, int layerTicks) {
        Data data = data(world);
        boolean fresh = !data.cycle.active();
        int seconds = peakSeconds > 0 ? peakSeconds : randomPeakSeconds(world.rand);
        if (fresh) {
            data.windAngle = world.rand.nextDouble() * Math.PI * 2;
            float length = StormRoll.length(seconds, Config.blizzardMinPeakSeconds, Config.blizzardMaxPeakSeconds);
            data.windSpeed = StormRoll.windSpeed(length, world.rand.nextFloat());
        }
        if (windSpeed > 0) data.windSpeed = windSpeed;
        if (layerTicks > 0) data.rolledLayerTicks = layerTicks;
        else if (fresh) data.rolledLayerTicks = StormRoll.layerTicks(data.windSpeed);
        data.cycle.start(seconds * TICKS_PER_SECOND);

        // The storm needs the weather on. Vanilla sends the rain to clients itself.
        WorldInfo info = world.getWorldInfo();
        info.setRaining(true);
        info.setRainTime(Math.max(info.getRainTime(), data.cycle.totalTicksLeft()));
        data.markDirty();
        sync(data);
    }

    /** Fades the storm out. The weather itself is left alone. */
    static void stop(World world) {
        Data data = data(world);
        data.cycle.end();
        data.markDirty();
        sync(data);
    }

    /** Sends on the mod's channel, which other parts of the mod share. */
    public static void send(IMessage message, EntityPlayerMP player) {
        network.sendTo(message, player);
    }

    static String snowStats() {
        return SNOW.stats();
    }

    private static int randomPeakSeconds(Random random) {
        int min = Config.blizzardMinPeakSeconds;
        int max = Math.max(min, Config.blizzardMaxPeakSeconds);
        return min + random.nextInt(max - min + 1);
    }

    @SubscribeEvent
    public void onWorldTick(TickEvent.WorldTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.world instanceof WorldServer)
            || event.world.provider.dimensionId != 0) return;

        World world = event.world;
        Data data = data(world);
        if (!Config.blizzardEnabled || !Season.isWinter()) {
            if (data.cycle.active()) {
                data.cycle.clear();
                data.markDirty();
                sync(data);
            }
            return;
        }

        // The flag in WorldInfo, since World.isRaining() lags until the rain has faded in.
        WorldInfo info = world.getWorldInfo();
        boolean raining = info.isRaining();
        // A winter thunderstorm comes as a blizzard instead. Taking the thunder away at once stops any lightning.
        if (raining && info.isThundering()) {
            info.setThundering(false);
            // As long as vanilla waits between storms.
            info.setThunderTime(world.rand.nextInt(168000) + 12000);
            if (!data.cycle.active()) {
                start(world, 0, 0, 0);
                return;
            }
        }
        if (!data.cycle.active()) return;

        BlizzardCycle.Phase before = data.cycle.phase();
        // Sleeping or a command cleared the weather. Fade out rather than turning it back on.
        if (!raining) data.cycle.end();
        data.cycle.tick();
        data.windAngle += (world.rand.nextDouble() * 2 - 1) * WIND_TURN;
        data.markDirty();

        if (data.cycle.phase() != before || world.getTotalWorldTime() % SYNC_TICKS == 0) sync(data);
        SNOW.tick((WorldServer) world, data.cycle.intensity(), data.windAngle, data.layerTicks());
        WindPush.pushMobs(world, data.cycle.intensity(), data.windAngle, data.windSpeed);
    }

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        syncTo(event.player);
    }

    @SubscribeEvent
    public void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        syncTo(event.player);
    }

    @SubscribeEvent
    public void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        syncTo(event.player);
    }

    private static void sync(Data data) {
        network.sendToDimension(message(data), 0);
    }

    private static void syncTo(EntityPlayer player) {
        if (!(player instanceof EntityPlayerMP)) return;
        BlizzardMessage message = player.dimension == 0 ? message(data(((EntityPlayerMP) player).worldObj))
            : new BlizzardMessage(0, 0, 0);
        network.sendTo(message, (EntityPlayerMP) player);
    }

    /** Sends the strength due by the next sync, for the client to ease towards. */
    private static BlizzardMessage message(Data data) {
        return new BlizzardMessage(data.cycle.intensityIn(SYNC_TICKS), (float) data.windAngle, data.windSpeed);
    }
}
