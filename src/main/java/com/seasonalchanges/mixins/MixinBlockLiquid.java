package com.seasonalchanges.mixins;

import net.minecraft.block.Block;
import net.minecraft.block.BlockLiquid;
import net.minecraft.block.material.Material;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;

import com.seasonalchanges.water.VanillaWater;

/**
 * Shallow water lets light through. A film appearing or drying up then leaves the height map alone, which spares the
 * client a sky-light recheck down to the lowest point of the neighbouring chunks each time. Lava is left alone.
 */
@Mixin(BlockLiquid.class)
public abstract class MixinBlockLiquid extends Block {

    protected MixinBlockLiquid(Material material) {
        super(material);
    }

    @Override
    public int getLightOpacity(IBlockAccess world, int x, int y, int z) {
        if (getMaterial() == Material.water && isLoaded(world, x, z)
            && VanillaWater.isClear(world.getBlockMetadata(x, y, z))) {
            return 0;
        }
        return super.getLightOpacity(world, x, y, z);
    }

    /**
     * A chunk being generated asks for opacity before it is registered, and reading the world then would load or
     * generate that same chunk again. Such water counts as plain water.
     */
    private static boolean isLoaded(IBlockAccess world, int x, int z) {
        return !(world instanceof World) || ((World) world).getChunkProvider()
            .chunkExists(x >> 4, z >> 4);
    }
}
