package com.seasonalchanges.mixins;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemBucket;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.seasonalchanges.water.VanillaWater;
import com.seasonalchanges.water.VanillaWaterGrid;

/** Emptying a water bucket into water adds to it, where vanilla would overwrite it and lose the difference. */
@Mixin(ItemBucket.class)
public class MixinItemBucket {

    @Shadow
    private Block isFull;

    @Inject(method = "tryPlaceContainedLiquid", at = @At("HEAD"), cancellable = true)
    private void seasonalchanges$pourIntoWater(World world, int x, int y, int z, CallbackInfoReturnable<Boolean> cir) {
        if (isFull != Blocks.flowing_water || world.provider.isHellWorld) return;
        if (!VanillaWaterGrid.isVanillaWater(world.getBlock(x, y, z))) return;

        cir.setReturnValue(VanillaWater.pourBucket(world, x, y, z));
    }
}
