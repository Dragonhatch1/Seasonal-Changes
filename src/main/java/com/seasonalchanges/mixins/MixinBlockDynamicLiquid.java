package com.seasonalchanges.mixins;

import java.util.Random;

import net.minecraft.block.Block;
import net.minecraft.block.BlockDynamicLiquid;
import net.minecraft.block.material.Material;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.seasonalchanges.water.VanillaWater;

/** Replaces vanilla water flow (including infinite sources) with finite flow. Lava is left alone. */
@Mixin(BlockDynamicLiquid.class)
public class MixinBlockDynamicLiquid {

    @Inject(method = "updateTick", at = @At("HEAD"), cancellable = true)
    private void seasonalchanges$finiteWater(World world, int x, int y, int z, Random random, CallbackInfo ci) {
        if (((Block) (Object) this).getMaterial() != Material.water) return;

        ci.cancel();
        VanillaWater.tick(world, x, y, z, random);
    }
}
