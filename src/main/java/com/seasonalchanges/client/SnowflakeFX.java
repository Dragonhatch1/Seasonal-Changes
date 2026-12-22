package com.seasonalchanges.client;

import net.minecraft.client.particle.EntityFX;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;

/** A snowflake blown along the wind. It passes through blocks, and goes once it gets under cover. */
public class SnowflakeFX extends EntityFX {

    static final int MAX_AGE = 30;
    /** Ticks a flake lasts on average, in the open. */
    static final float MEAN_LIFE = 23.5F;

    SnowflakeFX(World world, double x, double y, double z, double speedX, double speedY, double speedZ) {
        super(world, x, y, z);
        motionX = speedX;
        motionY = speedY;
        motionZ = speedZ;
        noClip = true;
        particleMaxAge = MAX_AGE / 2 + rand.nextInt(MAX_AGE / 2 + 1);
        particleScale = 0.8F + rand.nextFloat() * 0.9F;
        particleRed = particleGreen = particleBlue = 1;
        particleAlpha = 0.85F;
        // The smallest round puffs in the vanilla particle sheet.
        setParticleTextureIndex(rand.nextInt(3));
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
        setPosition(posX + motionX, posY + motionY, posZ + motionZ);
        // Under a roof or into the ground.
        if (posY < worldObj.getPrecipitationHeight(MathHelper.floor_double(posX), MathHelper.floor_double(posZ))) {
            setDead();
        }
    }
}
