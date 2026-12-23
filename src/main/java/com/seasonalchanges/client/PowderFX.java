package com.seasonalchanges.client;

import net.minecraft.client.particle.EntityFX;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;

/**
 * A puff of an avalanche's powder cloud: bigger, slower and longer lived than a snowflake. It does not mind cover, so
 * it
 * shows under trees.
 */
public class PowderFX extends EntityFX {

    static final int MIN_AGE = 30;
    static final int MAX_AGE = 50;
    private static final double DRAG = 0.93;
    private static final double FALL = 0.008;
    private static final float ALPHA = 0.8F;

    PowderFX(World world, double x, double y, double z, double speedX, double speedY, double speedZ) {
        super(world, x, y, z);
        motionX = speedX;
        motionY = speedY;
        motionZ = speedZ;
        noClip = true;
        particleMaxAge = MIN_AGE + rand.nextInt(MAX_AGE - MIN_AGE + 1);
        particleScale = 5 + rand.nextFloat() * 6;
        particleRed = particleGreen = particleBlue = 0.95F + rand.nextFloat() * 0.05F;
        particleAlpha = ALPHA;
        // The round puffs in the vanilla particle sheet, from the middle sizes up.
        setParticleTextureIndex(3 + rand.nextInt(5));
    }

    @Override
    public void onUpdate() {
        prevPosX = posX;
        prevPosY = posY;
        prevPosZ = posZ;
        if (particleAge++ >= particleMaxAge) {
            setDead();
            return;
        }
        motionX *= DRAG;
        motionY = motionY * DRAG - FALL;
        motionZ *= DRAG;
        setPosition(posX + motionX, posY + motionY, posZ + motionZ);
        // Thins out over the second half of its life.
        particleAlpha = ALPHA * Math.min(1, 2F * (particleMaxAge - particleAge) / particleMaxAge);
        // Into the ground or a wall, where it would be drawn black.
        if (worldObj
            .getBlock(MathHelper.floor_double(posX), MathHelper.floor_double(posY), MathHelper.floor_double(posZ))
            .isOpaqueCube()) setDead();
    }
}
