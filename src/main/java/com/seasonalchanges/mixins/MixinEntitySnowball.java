package com.seasonalchanges.mixins;

import net.minecraft.entity.projectile.EntitySnowball;
import net.minecraft.util.MovingObjectPosition;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.seasonalchanges.Snowballs;

/** Forge 1.7.10 has no event for a projectile landing. */
@Mixin(EntitySnowball.class)
public class MixinEntitySnowball {

    @Inject(method = "onImpact", at = @At("HEAD"))
    private void seasonalchanges$leaveSnow(MovingObjectPosition hit, CallbackInfo ci) {
        Snowballs.impact((EntitySnowball) (Object) this, hit);
    }
}
