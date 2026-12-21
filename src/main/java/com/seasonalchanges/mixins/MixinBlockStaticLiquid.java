package com.seasonalchanges.mixins;

import java.util.Random;

import net.minecraft.block.Block;
import net.minecraft.block.BlockStaticLiquid;
import net.minecraft.block.material.Material;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.seasonalchanges.Config;
import com.seasonalchanges.water.CellularWater;
import com.seasonalchanges.water.VanillaWater;

/**
 * Still water runs finite flow itself. Vanilla turns still water into flowing water whenever a neighbour changes, and
 * finite flow turned it back once it settled: two block changes, each redrawn on the client, with no visible
 * difference.
 * Lava is left alone.
 */
@Mixin(BlockStaticLiquid.class)
public class MixinBlockStaticLiquid {

    @Inject(method = "onNeighborBlockChange", at = @At("HEAD"), cancellable = true)
    private void seasonalchanges$wakeInPlace(World world, int x, int y, int z, Block neighbor, CallbackInfo ci) {
        Block self = (Block) (Object) this;
        if (self.getMaterial() != Material.water) return;

        ci.cancel();
        if (Config.cellularWater) CellularWater.wake(world, x, y, z);
        else world.scheduleBlockUpdate(x, y, z, self, self.tickRate(world));
    }

    @Inject(method = "updateTick", at = @At("HEAD"), cancellable = true)
    private void seasonalchanges$finiteWater(World world, int x, int y, int z, Random random, CallbackInfo ci) {
        if (((Block) (Object) this).getMaterial() != Material.water) return;

        ci.cancel();
        VanillaWater.tick(world, x, y, z, random);
    }
}
