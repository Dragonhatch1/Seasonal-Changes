package com.seasonalchanges;

import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.projectile.EntitySnowball;
import net.minecraft.init.Blocks;
import net.minecraft.util.Facing;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.World;

import com.seasonalchanges.avalanche.AvalancheTriggers;

/** What a snowball does where it lands, on the server: leaves a layer of snow and may set off a slope. */
public final class Snowballs {

    /** How far snow falls from where a ball burst against a wall or in the air. */
    private static final int FALL = 8;

    private Snowballs() {}

    public static void impact(EntitySnowball ball, MovingObjectPosition hit) {
        World world = ball.worldObj;
        if (world.isRemote) return;

        int x;
        int y;
        int z;
        if (hit.entityHit != null) {
            Entity struck = hit.entityHit;
            x = MathHelper.floor_double(struck.posX);
            y = MathHelper.floor_double(struck.boundingBox.minY);
            z = MathHelper.floor_double(struck.posZ);
        } else {
            x = hit.blockX;
            y = hit.blockY;
            z = hit.blockZ;
        }

        EntityLivingBase thrower = ball.getThrower();
        // Scored before the new layer is laid.
        AvalancheTriggers.snowball(world, thrower, x, y, z);

        // Nothing stays in the Nether.
        if (world.provider.isHellWorld) return;
        if (hit.entityHit == null) {
            Block block = world.getBlock(x, y, z);
            // Snow and grass are landed in; anything else is landed against.
            if (block != Blocks.snow_layer && !isGrass(block)) {
                x += Facing.offsetsXForSide[hit.sideHit];
                y += Facing.offsetsYForSide[hit.sideHit];
                z += Facing.offsetsZForSide[hit.sideHit];
            }
        }
        lay(world, thrower, x, y, z);
    }

    /** Lays one layer in this cell, or on the first thing under it that holds snow. */
    private static void lay(World world, EntityLivingBase thrower, int x, int y, int z) {
        if (isFull(world, x, y, z)) y++;
        for (int bottom = y - FALL; y > 0 && y >= bottom && y < world.getHeight(); y--) {
            Block block = world.getBlock(x, y, z);
            if (block == Blocks.snow_layer) {
                if (!isFull(world, x, y, z) && mayEdit(world, thrower, x, y, z)) {
                    // The metadata is one less than the layers.
                    int meta = world.getBlockMetadata(x, y, z) & 7;
                    world.setBlockMetadataWithNotify(x, y, z, meta + 1, 3);
                }
                return;
            }
            if (!block.isAir(world, x, y, z) && !isGrass(block)) return;
            if (Blocks.snow_layer.canPlaceBlockAt(world, x, y, z)) {
                if (mayEdit(world, thrower, x, y, z)) world.setBlock(x, y, z, Blocks.snow_layer, 0, 3);
                return;
            }
        }
    }

    private static boolean isGrass(Block block) {
        return block == Blocks.tallgrass || block == Blocks.deadbush;
    }

    private static boolean isFull(World world, int x, int y, int z) {
        return world.getBlock(x, y, z) == Blocks.snow_layer && (world.getBlockMetadata(x, y, z) & 7) == 7;
    }

    /** Keeps adventure mode and spawn protection. */
    private static boolean mayEdit(World world, EntityLivingBase thrower, int x, int y, int z) {
        if (!(thrower instanceof EntityPlayer)) return true;
        EntityPlayer player = (EntityPlayer) thrower;
        return player.capabilities.allowEdit && world.canMineBlock(player, x, y, z);
    }
}
