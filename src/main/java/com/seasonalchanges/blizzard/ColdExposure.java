package com.seasonalchanges.blizzard;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.DamageSource;
import net.minecraft.util.MathHelper;
import net.minecraft.world.EnumDifficulty;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.World;

import com.seasonalchanges.Config;
import com.seasonalchanges.avalanche.Burial;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * Chills players caught in a blizzard or buried in snow: slowness first, then damage. The meter is kept in the player's
 * own data, so it
 * is
 * saved on leaving and gone after death.
 */
public class ColdExposure {

    private static final String METER = "seasonalchangesCold";
    /** What the player's client was last told. */
    private static final String SENT = "seasonalchangesColdSent";
    private static final String NEAR_HEAT = "seasonalchangesNearHeat";

    /** Counts this player's own ticks. */
    private static final String TICKS = "seasonalchangesColdTicks";

    private static final int UPDATE_TICKS = 20;
    private static final int DAMAGE_TICKS = 40;
    private static final int HEAT_TICKS = 40;
    /** Outlasts the wait for the next update. */
    private static final int EFFECT_TICKS = 40;
    private static final float SYNC_STEP = 5;

    private static final int HEAT_RADIUS = 4;
    /** Block light below which nothing hot can be near, so there is nothing to look for. */
    private static final int HEAT_LIGHT = 8;

    private static final DamageSource FREEZING = new DamageSource("seasonalcold").setDamageBypassesArmor();

    static float meter(EntityPlayer player) {
        return player.getEntityData()
            .getFloat(METER);
    }

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof EntityPlayerMP)) return;

        EntityPlayerMP player = (EntityPlayerMP) event.player;
        NBTTagCompound data = player.getEntityData();
        // Counted here: these ticks follow the player's packets, and can skip or repeat a value of ticksExisted.
        int ticks = data.getInteger(TICKS) + 1;
        data.setInteger(TICKS, ticks);
        if (ticks % UPDATE_TICKS != 0 || !player.isEntityAlive()) return;

        // Creative players cannot be hurt, and are left alone altogether.
        boolean felt = Config.blizzardColdEnabled && !player.capabilities.disableDamage;
        float meter = felt ? update(player, data) : 0;
        data.setFloat(METER, meter);

        float sent = data.getFloat(SENT);
        if (Math.abs(meter - sent) >= SYNC_STEP || meter != sent && (meter == 0 || meter == ColdMeter.MAX)) {
            send(player, meter);
        }
        if (felt) affect(player, meter);
    }

    private static float update(EntityPlayerMP player, NBTTagCompound data) {
        World world = player.worldObj;
        float meter = data.getFloat(METER);
        int x = MathHelper.floor_double(player.posX);
        int z = MathHelper.floor_double(player.posZ);
        double headY = player.boundingBox.minY + 1.62;
        int y = Math.max(0, Math.min(255, MathHelper.floor_double(headY)));

        float gain = 0;
        float intensity = Blizzard.intensityAt(world, x, z);
        if (intensity > 0 && world.func_147478_e(x, y, z, false)) {
            float shelter = Shelter.at(world, player.posX, headY, player.posZ, Blizzard.data(world).windAngle);
            float exposure = ColdMeter.exposure(shelter, world.getSavedLightValue(EnumSkyBlock.Sky, x, y, z));
            gain = ColdMeter
                .gain(intensity, exposure, leatherPieces(player), player.isWet(), Config.blizzardSecondsToFreeze);
        }

        // Snow over the head chills in any weather, and the colder of the two counts.
        if (Burial.buried(world, player.posX, player.boundingBox.minY + Burial.PLAYER_EYES, player.posZ)) {
            float buried = ColdMeter.gain(1, 1, leatherPieces(player), false, Config.avalancheBuriedSecondsToFreeze);
            gain = Math.max(gain, buried);
        }

        // Looked for only when it matters, and less often than the rest.
        if (data.getInteger(TICKS) % HEAT_TICKS == 0) {
            data.setBoolean(NEAR_HEAT, (meter > 0 || gain > 0) && nearHeat(world, x, y, z));
        }
        return ColdMeter.next(meter, gain, data.getBoolean(NEAR_HEAT));
    }

    private static int leatherPieces(EntityPlayer player) {
        int pieces = 0;
        for (ItemStack stack : player.inventory.armorInventory) {
            if (stack != null && stack.getItem() instanceof ItemArmor
                && ((ItemArmor) stack.getItem()).getArmorMaterial() == ItemArmor.ArmorMaterial.CLOTH) {
                pieces++;
            }
        }
        return pieces;
    }

    /** Whether there is fire, lava or a burning furnace close by. */
    private static boolean nearHeat(World world, int x, int y, int z) {
        if (world.getSavedLightValue(EnumSkyBlock.Block, x, y, z) < HEAT_LIGHT) return false;
        for (int dx = -HEAT_RADIUS; dx <= HEAT_RADIUS; dx++) {
            for (int dz = -HEAT_RADIUS; dz <= HEAT_RADIUS; dz++) {
                for (int dy = -HEAT_RADIUS; dy <= HEAT_RADIUS; dy++) {
                    if (!world.blockExists(x + dx, y + dy, z + dz)) continue;
                    Block block = world.getBlock(x + dx, y + dy, z + dz);
                    if (block == Blocks.fire || block == Blocks.lava
                        || block == Blocks.flowing_lava
                        || block == Blocks.lit_furnace) return true;
                }
            }
        }
        return false;
    }

    private static void affect(EntityPlayerMP player, float meter) {
        if (meter < ColdMeter.CHILLED) return;
        boolean freezing = meter >= ColdMeter.FREEZING;
        player.addPotionEffect(new PotionEffect(Potion.moveSlowdown.id, EFFECT_TICKS, freezing ? 1 : 0, true));
        if (freezing) {
            player.addPotionEffect(new PotionEffect(Potion.digSlowdown.id, EFFECT_TICKS, 0, true));
        }
        if (meter >= ColdMeter.MAX && Config.blizzardColdDamage
            && player.getEntityData()
                .getInteger(TICKS) % DAMAGE_TICKS == 0
            && player.worldObj.difficultySetting != EnumDifficulty.PEACEFUL) {
            player.attackEntityFrom(FREEZING, 1);
        }
    }

    private static void send(EntityPlayerMP player, float meter) {
        player.getEntityData()
            .setFloat(SENT, meter);
        Blizzard.send(new ColdMessage(meter), player);
    }

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.player instanceof EntityPlayerMP) send((EntityPlayerMP) event.player, meter(event.player));
    }

    /** A new body starts warm, and the client has to hear of it. */
    @SubscribeEvent
    public void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.player instanceof EntityPlayerMP) send((EntityPlayerMP) event.player, meter(event.player));
    }
}
