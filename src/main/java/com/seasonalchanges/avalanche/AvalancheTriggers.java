package com.seasonalchanges.avalanche;

import java.util.ArrayDeque;
import java.util.Deque;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.passive.EntityHorse;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.event.world.ExplosionEvent;

import com.seasonalchanges.Config;
import com.seasonalchanges.avalanche.Avalanches.Best;
import com.seasonalchanges.blizzard.Blizzard;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * What sets slopes off without the command: players walking and digging on them or making a noise below them,
 * explosions near them, and now and then a blizzard by itself. Register on both the FML and the Forge bus.
 */
public class AvalancheTriggers {

    private static final int WALK_TICKS = 10;
    /** How far a player must have gone between two looks to count as walking, squared. */
    private static final double WALKED = 0.25;
    private static final float SPRINTING = 2;
    private static final float SNEAKING = 0.25F;
    private static final float DIGGING = 2;

    private static final int NATURAL_TICKS = 100;
    private static final int NATURAL_COLUMNS = 4;
    private static final int NATURAL_NEAR = 16;
    private static final int NATURAL_FAR = 64;
    private static final float NATURAL_SCORE = 0.7F;

    private static final int EXPLOSION_WARNING = 10;
    /** Explosions this close together are looked at once. */
    private static final int MERGE = 16;
    private static final int MERGE_TICKS = 20;
    /** How far under the surface something can happen and still shake it. */
    private static final int BLAST_DEPTH = 16;
    private static final int DIG_DEPTH = 2;
    /** How far round where a snowball lands a slope is looked for, and the spacing of the columns sampled. */
    private static final int SNOWBALL_SEARCH = 4;
    private static final int SNOWBALL_SAMPLE = 2;
    /** The chance a snowball sets off a fully unstable slope. */
    private static final float SNOWBALL_CHANCE = 0.08F;

    private static final String LAST_X = "seasonalchangesWalkX";
    private static final String LAST_Z = "seasonalchangesWalkZ";
    private static final String NOISE = "seasonalchangesNoise";
    private static final String NOISE_SHOWN = "seasonalchangesNoiseShown";

    /** Explosions waiting to be looked at, as x, y and z. */
    private static final Deque<int[]> explosions = new ArrayDeque<int[]>();
    private static int[] lastExplosion;
    private static long lastExplosionTime;

    static void clear() {
        explosions.clear();
        lastExplosion = null;
    }

    @SubscribeEvent
    public void onWorldTick(TickEvent.WorldTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.world instanceof WorldServer)
            || event.world.provider.dimensionId != 0) return;
        if (!Config.avalancheEnabled) {
            explosions.clear();
            return;
        }
        WorldServer world = (WorldServer) event.world;
        // One a tick, so that a chain of explosions cannot stall the server.
        if (!explosions.isEmpty()) explode(world, explosions.poll());

        long time = world.getTotalWorldTime();
        for (Object entry : world.playerEntities) {
            EntityPlayerMP player = (EntityPlayerMP) entry;
            // Each player on their own tick, so the work is spread out.
            long turn = time + player.getEntityId();
            if (turn % WALK_TICKS == 0) walk(world, player);
            if (turn % NATURAL_TICKS == 0) natural(world, player);
        }
    }

    private static void walk(WorldServer world, EntityPlayerMP player) {
        NBTTagCompound data = player.getEntityData();
        double dx = player.posX - data.getDouble(LAST_X);
        double dz = player.posZ - data.getDouble(LAST_Z);
        data.setDouble(LAST_X, player.posX);
        data.setDouble(LAST_Z, player.posZ);
        boolean moved = dx * dx + dz * dz >= WALKED && !player.capabilities.isFlying && player.isEntityAlive();
        // On a horse it is the horse that stands on the ground, and the rider is well above it.
        Entity standing = player.ridingEntity instanceof EntityHorse ? player.ridingEntity : player;
        listen(world, player, standing, moved);
        if (!moved || !standing.onGround) return;

        int x = MathHelper.floor_double(player.posX);
        int z = MathHelper.floor_double(player.posZ);
        SnowGround ground = new WorldSnowGround(world);
        int height = ground.ground(x, z);
        if (height == SnowGround.WALL) return;
        // On the slope itself, not in a cave under it or up a tree over it.
        double feet = standing.boundingBox.minY;
        if (feet < height - 0.1 || feet > height + ground.snow(x, z) / 8.0 + 1) return;
        disturb(world, ground, player, x, z, 1);
    }

    /** Fades a player's noise, adds their footsteps, shows them the meter and rolls whether a slope above hears. */
    private static void listen(WorldServer world, EntityPlayerMP player, Entity standing, boolean moved) {
        NBTTagCompound data = player.getEntityData();
        float noise = Noise.add(data.getFloat(NOISE), -Noise.FADE);
        // Hooves are loud at any pace. Sneaking on foot is silent.
        if (moved && standing != player) noise = Noise.add(noise, Noise.RIDING);
        else if (moved && !player.isSneaking()) {
            noise = Noise.add(noise, player.isSprinting() ? Noise.SPRINTING : Noise.WALKING);
        }
        if (Config.avalancheNoiseChancePercent == 0 || !player.isEntityAlive()) noise = 0;
        data.setFloat(NOISE, noise);

        int x = MathHelper.floor_double(player.posX);
        int z = MathHelper.floor_double(player.posZ);
        SnowGround ground = new WorldSnowGround(world);
        boolean shown = noise > 0 && Noise.snowAbout(ground, x, z);
        // Sent once more on going quiet, to clear the meter.
        if (shown || data.getBoolean(NOISE_SHOWN)) {
            Blizzard.send(new NoiseMessage(shown ? noise : 0), player);
        }
        data.setBoolean(NOISE_SHOWN, shown);
        if (!shown) return;

        // Rolled first: the search is by far the costliest part.
        float chance = Config.avalancheNoiseChancePercent / 100F * Noise.loudness(noise);
        float roll = world.rand.nextFloat();
        if (roll >= chance) return;
        // Under a roof or in a cave the noise does not get out.
        int height = ground.ground(x, z);
        double feet = standing.boundingBox.minY;
        if (height == SnowGround.WALL || feet < height - 0.1) return;
        Best best = Noise.above(ground, x, z, feet);
        if (best != null && roll < chance * best.score) {
            Avalanches.start(world, best.x, best.z, Config.avalancheWarningTicks, player);
        }
    }

    /** Adds to the noise of a player in the overworld. Heard at the next look at them. */
    private static void noise(Object entity, float more) {
        if (!Config.avalancheEnabled || !(entity instanceof EntityPlayerMP) || entity instanceof FakePlayer) return;
        EntityPlayerMP player = (EntityPlayerMP) entity;
        if (player.dimension != 0) return;
        NBTTagCompound data = player.getEntityData();
        data.setFloat(NOISE, Noise.add(data.getFloat(NOISE), more));
    }

    @SubscribeEvent
    public void onJump(LivingEvent.LivingJumpEvent event) {
        // A horse jumps for its rider.
        if (event.entityLiving instanceof EntityHorse) noise(event.entityLiving.riddenByEntity, Noise.HORSE_JUMPING);
        else noise(event.entityLiving, event.entityLiving.isSneaking() ? Noise.SNEAK_JUMPING : Noise.JUMPING);
    }

    @SubscribeEvent
    public void onFall(LivingFallEvent event) {
        noise(event.entityLiving, Noise.landing(event.distance));
    }

    /** Rolls whether what a player does sets off the column, with the square of its score. */
    private static void disturb(WorldServer world, SnowGround ground, EntityPlayerMP player, int x, int z,
        float weight) {
        float chance = Config.avalanchePlayerChancePercent / 100F * weight;
        if (player.isSneaking()) chance *= SNEAKING;
        else if (player.isSprinting()) chance *= SPRINTING;

        // Rolled first: the score is never more than 1, and costs far more to find.
        float roll = world.rand.nextFloat();
        if (roll >= chance) return;
        float score = SlopeRisk.score(ground, x, z);
        if (roll < chance * score * score) {
            Avalanches.start(world, x, z, Config.avalancheWarningTicks, player);
        }
    }

    /** Last, so that a break another mod has refused does not count. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onBreak(BlockEvent.BreakEvent event) {
        World world = event.world;
        EntityPlayer player = event.getPlayer();
        if (!Config.avalancheEnabled || !(world instanceof WorldServer)
            || world.provider.dimensionId != 0
            || !(player instanceof EntityPlayerMP)
            || player instanceof FakePlayer) return;
        noise(player, Noise.DIGGING);

        SnowGround ground = new WorldSnowGround(world);
        int height = ground.ground(event.x, event.z);
        if (height == SnowGround.WALL || event.y < height - DIG_DEPTH) return;
        disturb((WorldServer) world, ground, (EntityPlayerMP) player, event.x, event.z, DIGGING);
    }

    /**
     * A snowball landing on a slope, which counts however far off it was thrown from. Only players' count, so snow
     * golems do not bring slopes down.
     */
    public static void snowball(World world, EntityLivingBase thrower, int x, int y, int z) {
        if (!Config.avalancheEnabled || !(world instanceof WorldServer)
            || world.provider.dimensionId != 0
            || !(thrower instanceof EntityPlayerMP)
            || thrower instanceof FakePlayer
            || !Avalanches.roomFor(x, z)) return;

        // Rolled first: the score is never more than 1, and costs far more to find.
        float chance = SNOWBALL_CHANCE;
        float roll = world.rand.nextFloat();
        if (roll >= chance) return;

        SnowGround ground = new WorldSnowGround(world);
        int height = ground.ground(x, z);
        if (height == SnowGround.WALL || y < height - DIG_DEPTH) return;
        // A ball thrown at a ridge often lands on its flat top, just back from where it would break.
        Best best = Avalanches.steepest(ground, x, z, SNOWBALL_SEARCH, SNOWBALL_SAMPLE);
        if (best.score >= Avalanches.UNSTABLE && roll < chance * best.score) {
            Avalanches
                .start((WorldServer) world, best.x, best.z, Config.avalancheWarningTicks, (EntityPlayerMP) thrower);
        }
    }

    /** Only queued here: the blocks have not been destroyed yet. */
    @SubscribeEvent
    public void onExplosion(ExplosionEvent.Detonate event) {
        if (!Config.avalancheEnabled || !Config.avalancheExplosions
            || event.world.isRemote
            || event.world.provider.dimensionId != 0) return;

        int[] at = { MathHelper.floor_double(event.explosion.explosionX),
            MathHelper.floor_double(event.explosion.explosionY), MathHelper.floor_double(event.explosion.explosionZ) };
        for (int[] other : explosions) {
            if (close(at, other)) return;
        }
        explosions.add(at);
    }

    private static boolean close(int[] a, int[] b) {
        long dx = a[0] - b[0];
        long dz = a[2] - b[2];
        return dx * dx + dz * dz <= MERGE * MERGE;
    }

    private static void explode(WorldServer world, int[] at) {
        if (!Avalanches.roomFor(at[0], at[2])) return;
        long time = world.getTotalWorldTime();
        // A chain of explosions in one place would otherwise search it over and over.
        if (lastExplosion != null && close(at, lastExplosion) && time - lastExplosionTime < MERGE_TICKS) return;
        lastExplosion = at;
        lastExplosionTime = time;

        SnowGround ground = new WorldSnowGround(world);
        int height = ground.ground(at[0], at[2]);
        if (height == SnowGround.WALL || at[1] < height - BLAST_DEPTH) return;
        Best best = Avalanches.steepest(ground, at[0], at[2]);
        if (best.score >= Avalanches.UNSTABLE) Avalanches.start(world, best.x, best.z, EXPLOSION_WARNING, null);
    }

    private static void natural(WorldServer world, EntityPlayerMP player) {
        int x = MathHelper.floor_double(player.posX);
        int z = MathHelper.floor_double(player.posZ);
        if (Blizzard.intensityAt(world, x, z) <= 0) return;

        SnowGround ground = new WorldSnowGround(world);
        for (int i = 0; i < NATURAL_COLUMNS; i++) {
            // Rolled first, to score only the columns that would go.
            if (world.rand.nextInt(100) >= Config.avalancheNaturalChancePercent) continue;
            double angle = world.rand.nextDouble() * Math.PI * 2;
            double away = NATURAL_NEAR + world.rand.nextDouble() * (NATURAL_FAR - NATURAL_NEAR);
            int atX = x + MathHelper.floor_double(Math.cos(angle) * away);
            int atZ = z + MathHelper.floor_double(Math.sin(angle) * away);
            if (SlopeRisk.score(ground, atX, atZ) >= NATURAL_SCORE) {
                Avalanches.start(world, atX, atZ, Config.avalancheWarningTicks, null);
            }
        }
    }
}
