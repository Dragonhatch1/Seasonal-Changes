package com.seasonalchanges.blizzard;

import java.util.List;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.util.MathHelper;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.World;

/**
 * The shove of the wind. Mobs are pushed here, on the server; players move on their own computer, so the client pushes
 * them.
 */
public final class WindPush {

    /**
     * Speed added each tick to a player on the ground in the open, at full strength. Walking gains about 0.1 a tick, so
     * walking into the wind always works.
     */
    public static final double GROUND = 0.024;
    /** In the air there is far less to slow a push down, or to walk against it with. */
    public static final double AIR = 0.008;
    public static final double SNEAKING = 0.35;

    private static final int MOB_TICKS = 4;
    private static final double MOB_PUSH = 0.06;
    private static final double PLAYER_RANGE = 32;

    private WindPush() {}

    static void pushMobs(World world, float intensity, double windAngle, float windSpeed) {
        double push = MOB_PUSH * intensity * windSpeed;
        if (push <= 0 || world.playerEntities.isEmpty()) return;

        List<?> entities = world.loadedEntityList;
        for (int i = 0; i < entities.size(); i++) {
            Entity entity = (Entity) entities.get(i);
            // Each mob on its own tick of the four, so the work is spread out.
            if (!(entity instanceof EntityLiving) || (entity.ticksExisted + entity.getEntityId()) % MOB_TICKS != 0
                || entity.riddenByEntity != null
                || entity.ridingEntity != null
                || entity.isInWater()
                || world.getClosestPlayerToEntity(entity, PLAYER_RANGE) == null) continue;

            int x = MathHelper.floor_double(entity.posX);
            int z = MathHelper.floor_double(entity.posZ);
            double headY = entity.boundingBox.minY + entity.getEyeHeight();
            int y = Math.max(0, Math.min(255, MathHelper.floor_double(headY)));
            // Sky light first: it rules out the mobs underground and indoors most cheaply.
            int skyLight = world.getSavedLightValue(EnumSkyBlock.Sky, x, y, z);
            if (skyLight == 0 || !world.func_147478_e(x, y, z, false)
                || Shelter.outOfWind(world, entity.posX, headY, entity.posZ, windAngle)) continue;

            float exposure = ColdMeter
                .exposure(Shelter.at(world, entity.posX, headY, entity.posZ, windAngle), skyLight);
            entity.motionX += Math.cos(windAngle) * push * exposure;
            entity.motionZ += Math.sin(windAngle) * push * exposure;
        }
    }
}
