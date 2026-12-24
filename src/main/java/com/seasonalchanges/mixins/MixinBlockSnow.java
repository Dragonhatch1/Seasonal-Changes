package com.seasonalchanges.mixins;

import net.minecraft.block.Block;
import net.minecraft.block.BlockSnow;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Snow that avalanches lay on ice stays there. Vanilla removes it at the next neighbour update, as snow cannot be
 * placed on ice. Only staying is changed: players and weather still cannot put snow there.
 */
@Mixin(BlockSnow.class)
public class MixinBlockSnow {

    /** func_150155_m removes the snow if it can no longer be where it is, and says whether it stayed. */
    @Inject(method = "func_150155_m", at = @At("HEAD"), cancellable = true)
    private void seasonalchanges$stayOnIce(World world, int x, int y, int z, CallbackInfoReturnable<Boolean> cir) {
        Block below = world.getBlock(x, y - 1, z);
        if (below == Blocks.ice || below == Blocks.packed_ice) cir.setReturnValue(true);
    }
}
