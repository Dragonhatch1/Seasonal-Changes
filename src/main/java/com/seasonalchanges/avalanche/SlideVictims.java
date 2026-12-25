package com.seasonalchanges.avalanche;

import java.util.List;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.DamageSource;
import net.minecraft.util.MathHelper;
import net.minecraft.world.EnumDifficulty;
import net.minecraft.world.WorldServer;

import com.seasonalchanges.Config;
import com.seasonalchanges.blizzard.Blizzard;

/** Pushes and hurts what a slide's moving snow is on. */
final class SlideVictims {

    private static final DamageSource AVALANCHE = new DamageSource("seasonalavalanche");
    /** When an entity was last hurt, so that it is hurt only so often, by all slides together. */
    private static final String HURT = "seasonalchangesAvalancheHurt";
    private static final int HURT_TICKS = 10;
    private static final float FULL_FORCE_LAYERS = 16;
    private static final float MIN_FORCE = 0.2F;
    private static final double MOB_PUSH = 0.35;
    /** Below this energy the snow has nearly stopped, and does half the harm. */
    private static final float SLOW = 4;

    /** Blocks from a breaking column within which the player who set it off goes down with it. */
    private static final double GRIP = 3;
    /** How far above that column's snow their feet may be, in blocks: at the top edge, or just over it. */
    private static final double GRIP_HEIGHT = 3;
    /** Blocks from moving snow within which a caught player stays caught. */
    private static final double REACH = 8;
    /** A caught player this far ahead of the snow is not pushed, so that it can catch them up. */
    private static final float AHEAD = 3;

    private SlideVictims() {}

    /**
     * Whether a player at this place goes down with the snow about to leave this column. Call before the snow is taken.
     */
    static boolean grips(SnowGround ground, EntityPlayerMP player, int x, int z) {
        double dx = x + 0.5 - player.posX;
        double dz = z + 0.5 - player.posZ;
        if (dx * dx + dz * dz > GRIP * GRIP) return false;
        int height = ground.ground(x, z);
        if (height == SnowGround.WALL) return false;
        double feet = player.boundingBox.minY;
        return feet >= height - 0.5 && feet <= height + ground.snow(x, z) / 8.0 + GRIP_HEIGHT;
    }

    /**
     * Drags along the player caught in this slide. Called every tick, after the snow has moved, so that this push is
     * the one that counts. Returns false once they are clear of it.
     */
    static boolean carry(WorldServer world, Slide slide, EntityPlayerMP player) {
        if (player.worldObj != world || !world.playerEntities.contains(player)
            || !player.isEntityAlive()
            || player.capabilities.disableDamage) return false;
        Slide.Heading heading = slide.heading(player.posX, player.posZ, REACH);
        if (heading == null) return false;
        if (player.ridingEntity == null && heading.lead <= AHEAD) {
            Blizzard.send(new CarriedMessage(heading.directionX, heading.directionZ, 1), player);
        }
        return true;
    }

    /** Called after each step of a slide. */
    static void hit(WorldServer world, SnowGround ground, Slide slide) {
        int minX = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (Slide.Flow flow : slide.flows()) {
            minX = Math.min(minX, flow.x);
            minZ = Math.min(minZ, flow.z);
            maxX = Math.max(maxX, flow.x);
            maxZ = Math.max(maxZ, flow.z);
        }
        if (minX > maxX) return;

        AxisAlignedBB box = AxisAlignedBB.getBoundingBox(minX, 0, minZ, maxX + 1, world.getHeight() + 2, maxZ + 1);
        List<?> found = world.getEntitiesWithinAABB(EntityLivingBase.class, box);
        for (Object entry : found) {
            EntityLivingBase entity = (EntityLivingBase) entry;
            if (!entity.isEntityAlive()) continue;
            Slide.Flow flow = slide.at(MathHelper.floor_double(entity.posX), MathHelper.floor_double(entity.posZ));
            if (flow == null || !within(ground, flow, entity.boundingBox.minY)) continue;
            strike(world, entity, flow);
        }
    }

    /** Whether feet at this height are between the ground and a block above the snow. */
    private static boolean within(SnowGround ground, Slide.Flow flow, double feet) {
        int height = ground.ground(flow.x, flow.z);
        if (height == SnowGround.WALL || feet < height - 0.01) return false;
        return feet <= height + (ground.snow(flow.x, flow.z) + flow.mass) / 8.0 + 1;
    }

    private static void strike(WorldServer world, EntityLivingBase entity, Slide.Flow flow) {
        float length = MathHelper.sqrt_float(flow.directionX * flow.directionX + flow.directionZ * flow.directionZ);
        float directionX = length > 0 ? flow.directionX / length : 0;
        float directionZ = length > 0 ? flow.directionZ / length : 0;
        float force = Math.max(MIN_FORCE, Math.min(1, flow.mass / FULL_FORCE_LAYERS));

        if (entity instanceof EntityPlayerMP) {
            EntityPlayerMP player = (EntityPlayerMP) entity;
            // Creative players cannot be hurt, and are left alone altogether.
            if (player.capabilities.disableDamage) return;
            // Players move on their own computer, which has to do the pushing.
            Blizzard.send(new CarriedMessage(directionX, directionZ, force), player);
        } else if (entity.riddenByEntity == null) {
            Entity moved = entity.ridingEntity != null ? entity.ridingEntity : entity;
            moved.motionX += directionX * MOB_PUSH * force;
            moved.motionZ += directionZ * MOB_PUSH * force;
        }
        hurt(world, entity, flow.energy, force);
    }

    private static void hurt(WorldServer world, EntityLivingBase entity, float energy, float force) {
        if (!Config.avalancheDamage || world.difficultySetting == EnumDifficulty.PEACEFUL) return;
        long now = world.getTotalWorldTime();
        long last = entity.getEntityData()
            .getLong(HURT);
        // A time in the future is left over from another world or a rolled back one.
        if (now >= last && now - last < HURT_TICKS) return;
        entity.getEntityData()
            .setLong(HURT, now);
        // In half hearts: 10 at the least force, 24 at full.
        float damage = 6.5F + 17.5F * force;
        entity.attackEntityFrom(AVALANCHE, energy < SLOW ? damage / 2 : damage);
    }
}
