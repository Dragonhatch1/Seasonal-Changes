package com.seasonalchanges.mixins;

import net.minecraft.entity.passive.EntitySquid;
import net.minecraft.entity.passive.EntityWaterMob;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;

/**
 * Stops currents from sweeping squid away on the client. The server sets a squid's motion anew every tick, so the push
 * of flowing water never builds up there, but the client only adds to it: squid shot off and then snapped back to where
 * the server had them. Vanilla has this too, but its oceans have no currents to show it. The server still pushes them.
 */
@Mixin(EntitySquid.class)
public abstract class MixinEntitySquid extends EntityWaterMob {

    protected MixinEntitySquid(World world) {
        super(world);
    }

    @Override
    public boolean isPushedByWater() {
        return !worldObj.isRemote && super.isPushedByWater();
    }
}
