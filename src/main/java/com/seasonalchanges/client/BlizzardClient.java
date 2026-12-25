package com.seasonalchanges.client;

import java.util.Random;

import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityClientPlayerMP;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.potion.Potion;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.World;
import net.minecraftforge.client.event.EntityViewRenderEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;

import org.lwjgl.opengl.GL11;

import com.seasonalchanges.Config;
import com.seasonalchanges.SeasonalChanges;
import com.seasonalchanges.blizzard.Blizzard;
import com.seasonalchanges.blizzard.BlizzardView;
import com.seasonalchanges.blizzard.ColdMeter;
import com.seasonalchanges.blizzard.Shelter;
import com.seasonalchanges.blizzard.Whiteout;
import com.seasonalchanges.blizzard.WindPush;

import cpw.mods.fml.client.event.ConfigChangedEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.network.FMLNetworkEvent;

/** What a player sees and hears of a blizzard: fog, its colour, blown snow and wind. */
public class BlizzardClient {

    /** Ticks between syncs from the server, which sends the strength due by the next one. */
    private static final int SYNC_TICKS = 100;
    /** Ticks between looks at what shelters the player. */
    private static final int SHELTER_TICKS = 10;
    /** Most the shown strength changes in a tick, so doorways and biome edges do not pop: 2 seconds end to end. */
    private static final float EASE = 1 / 40F;
    private static final int FLAKE_RADIUS = 12;
    private static final double FLAKE_SPEED = 0.9;
    private static final float VOLUME = 1F;
    private static final int SOUND_RETRY_TICKS = 20;

    private static final ResourceLocation VIGNETTE = new ResourceLocation("textures/misc/vignette.png");

    private static final int METER_WIDTH = 60;

    private final Random random = new Random();

    private World world;
    /** The storm's strength, easing towards what the server last sent. */
    private float storm;
    private float target;
    private float stormStep;
    /** How much of it reaches this player, for the sound of the wind. */
    private float strength;
    /** How thick its fog is for them, this tick and last, for drawing between ticks. */
    private float fog;
    private float lastFog;
    private float shelter;
    private boolean outOfWind;
    private boolean cold;
    private int skyLight;
    private int ticks;
    private WindSound sound;
    private int soundWait;

    @SubscribeEvent
    public void onConfigChanged(ConfigChangedEvent.OnConfigChangedEvent event) {
        if (SeasonalChanges.MODID.equals(event.modID)) Config.applyClientSettings();
    }

    /** Forgets the storm on leaving, or the next world would open in it. */
    @SubscribeEvent
    public void onDisconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        BlizzardView.reset();
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;

        Minecraft minecraft = Minecraft.getMinecraft();
        EntityClientPlayerMP player = minecraft.thePlayer;
        if (minecraft.theWorld != world) {
            world = minecraft.theWorld;
            forget();
        }
        if (world == null || player == null || minecraft.isGamePaused()) return;

        int x = MathHelper.floor_double(player.posX);
        int z = MathHelper.floor_double(player.posZ);
        ease(Blizzard.intensityAt(world, x, z));

        lastFog = fog;
        // The fog is never thinner than the sound, so it is the last to clear.
        if (storm <= 0 && fog <= 0) {
            stopSound();
            ticks = 0;
            return;
        }

        if (ticks++ % SHELTER_TICKS == 0) {
            double headY = player.boundingBox.minY + 1.62;
            int y = MathHelper.floor_double(headY);
            shelter = Shelter.at(world, player.posX, headY, player.posZ, BlizzardView.windAngle);
            outOfWind = Shelter.outOfWind(world, player.posX, headY, player.posZ, BlizzardView.windAngle);
            cold = world.func_147478_e(x, y, z, false);
            skyLight = world.getSavedLightValue(EnumSkyBlock.Sky, x, Math.min(255, Math.max(0, y)), z);
        }
        float goal = cold ? storm * Whiteout.open(shelter, skyLight) : 0;
        strength = Whiteout.approach(strength, goal, EASE);
        fog = Whiteout.approach(fog, cold ? storm * Whiteout.fog(shelter, skyLight) : 0, EASE);

        push(player);
        spawnSnow(minecraft, player);
        playWind(minecraft, player);
    }

    /** Spreads each change from the server over the time until the next one. */
    private void ease(float sent) {
        if (sent != target) {
            target = sent;
            stormStep = Math.abs(sent - storm) / SYNC_TICKS;
        }
        storm = Whiteout.approach(storm, target, stormStep);
    }

    private void forget() {
        storm = 0;
        target = 0;
        strength = 0;
        fog = 0;
        lastFog = 0;
        ticks = 0;
        soundWait = 0;
        stopSound();
    }

    /** Shoves the player downwind. Done here, since players move on their own computer. */
    private void push(EntityClientPlayerMP player) {
        if (!cold || outOfWind || player.capabilities.isFlying || player.isRiding() || player.isInWater()) return;

        double push = storm * ColdMeter.exposure(shelter, skyLight)
            * BlizzardView.windSpeed
            * (player.onGround ? WindPush.GROUND : WindPush.AIR);
        if (player.isSneaking()) push *= WindPush.SNEAKING;
        player.motionX += Math.cos(BlizzardView.windAngle) * push;
        player.motionZ += Math.sin(BlizzardView.windAngle) * push;
    }

    /** Frost creeping in from the edges of the screen as the cold meter rises. */
    @SubscribeEvent
    public void onOverlay(RenderGameOverlayEvent.Post event) {
        float meter = BlizzardView.cold;
        if (event.type != RenderGameOverlayEvent.ElementType.HELMET || meter < ColdMeter.CHILLED) return;

        float frost = 0.35F + 0.65F * (meter - ColdMeter.CHILLED) / (ColdMeter.MAX - ColdMeter.CHILLED);
        double width = event.resolution.getScaledWidth_double();
        double height = event.resolution.getScaledHeight_double();

        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);
        // The vignette is black in the middle and white at the edges, and this brightens towards the colour there.
        OpenGlHelper.glBlendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_COLOR, 1, 0);
        GL11.glColor4f(0.75F * frost, 0.88F * frost, frost, 1);
        Minecraft.getMinecraft()
            .getTextureManager()
            .bindTexture(VIGNETTE);
        Tessellator tessellator = Tessellator.instance;
        tessellator.startDrawingQuads();
        tessellator.addVertexWithUV(0, height, -90, 0, 1);
        tessellator.addVertexWithUV(width, height, -90, 1, 1);
        tessellator.addVertexWithUV(width, 0, -90, 1, 0);
        tessellator.addVertexWithUV(0, 0, -90, 0, 0);
        tessellator.draw();

        GL11.glDepthMask(true);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glColor4f(1, 1, 1, 1);
        OpenGlHelper.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
    }

    /** The cold meter, beside the hotbar, while there is any cold to show. */
    @SubscribeEvent
    public void onHud(RenderGameOverlayEvent.Post event) {
        float meter = BlizzardView.cold;
        if (event.type != RenderGameOverlayEvent.ElementType.ALL || meter <= 0) return;

        int left = event.resolution.getScaledWidth() / 2 + 97;
        int bottom = event.resolution.getScaledHeight() - 3;
        int filled = Math.round(METER_WIDTH * meter / ColdMeter.MAX);
        // Pale blue, then deeper as each stage of the cold sets in.
        int colour = meter >= ColdMeter.FREEZING ? 0xFF3355FF : meter >= ColdMeter.CHILLED ? 0xFF55AAFF : 0xFFBBE6FF;

        Gui.drawRect(left - 1, bottom - 6, left + METER_WIDTH + 1, bottom + 1, 0xC0000000);
        Gui.drawRect(left, bottom - 5, left + filled, bottom, colour);
        Minecraft.getMinecraft().fontRenderer
            .drawStringWithShadow("Cold " + Math.round(meter), left, bottom - 16, 0xFFFFFF);
        GL11.glColor4f(1, 1, 1, 1);
    }

    private void spawnSnow(Minecraft minecraft, EntityClientPlayerMP player) {
        int setting = minecraft.gameSettings.particleSetting;
        float share = setting == 0 ? 1 : setting == 1 ? 0.5F : 0;
        int count = Math.round(storm * share * Config.blizzardSnowflakes / SnowflakeFX.MEAN_LIFE);
        // Vanilla drops the oldest particles past its limit, so make room for an avalanche's powder.
        if (AvalancheClient.cloudNear()) count /= 2;
        if (count <= 0) return;

        double windX = Math.cos(BlizzardView.windAngle) * FLAKE_SPEED;
        double windZ = Math.sin(BlizzardView.windAngle) * FLAKE_SPEED;
        // Spawned upwind, so they are around the player halfway through their life.
        double middleX = player.posX - windX * SnowflakeFX.MAX_AGE / 3;
        double middleZ = player.posZ - windZ * SnowflakeFX.MAX_AGE / 3;

        for (int i = 0; i < count; i++) {
            double x = middleX + (random.nextDouble() * 2 - 1) * FLAKE_RADIUS;
            double y = player.boundingBox.minY - 1 + random.nextDouble() * 10;
            double z = middleZ + (random.nextDouble() * 2 - 1) * FLAKE_RADIUS;
            int blockX = MathHelper.floor_double(x);
            int blockY = MathHelper.floor_double(y);
            int blockZ = MathHelper.floor_double(z);
            if (blockY < world.getPrecipitationHeight(blockX, blockZ)
                || !world.func_147478_e(blockX, blockY, blockZ, false)) continue;

            double gust = 0.7 + random.nextDouble() * 0.6;
            minecraft.effectRenderer.addEffect(
                new SnowflakeFX(world, x, y, z, windX * gust, -0.08 - random.nextDouble() * 0.1, windZ * gust));
        }
    }

    private void playWind(Minecraft minecraft, EntityClientPlayerMP player) {
        float volume = strength * VOLUME;
        if (volume < 0.02F) {
            stopSound();
            return;
        }
        // Respawning makes a new player, and leaves the sound with the old body.
        if (sound != null && !sound.follows(player)) {
            stopSound();
            soundWait = 0;
        }
        if (sound != null) sound.setVolume(volume);
        if (soundWait > 0) {
            soundWait--;
            return;
        }
        // Started anew if something else stopped it. The same sound cannot be played twice.
        if (sound == null || !minecraft.getSoundHandler()
            .isSoundPlaying(sound)) {
            stopSound();
            sound = new WindSound(player, volume);
            minecraft.getSoundHandler()
                .playSound(sound);
            soundWait = SOUND_RETRY_TICKS;
        }
    }

    private void stopSound() {
        if (sound == null) return;
        sound.stop();
        Minecraft.getMinecraft()
            .getSoundHandler()
            .stopSound(sound);
        sound = null;
    }

    private float shown(double partialTicks) {
        return lastFog + (fog - lastFog) * (float) partialTicks;
    }

    /** Draws the fog in. Vanilla does not send this underwater, in lava, in cloud fog or while blind. */
    @SubscribeEvent
    public void onRenderFog(EntityViewRenderEvent.RenderFogEvent event) {
        float shown = shown(event.renderPartialTicks);
        if (shown <= 0 || event.entity.worldObj != world) return;

        float start = GL11.glGetFloat(GL11.GL_FOG_START);
        float end = GL11.glGetFloat(GL11.GL_FOG_END);
        float newEnd = Whiteout.fogEnd(end, Config.blizzardFogDistance, shown);
        GL11.glFogf(GL11.GL_FOG_START, Whiteout.fogStart(start, end, newEnd, shown));
        GL11.glFogf(GL11.GL_FOG_END, newEnd);
    }

    /** Turns the fog grey-white, as bright as the time of day allows. */
    @SubscribeEvent
    public void onFogColor(EntityViewRenderEvent.FogColors event) {
        float shown = shown(event.renderPartialTicks);
        if (shown <= 0 || event.entity.worldObj != world) return;
        Material material = event.block.getMaterial();
        if (material == Material.water || material == Material.lava || event.entity.isPotionActive(Potion.blindness)) {
            return;
        }

        // The colour arrives with night and weather already in it, so its brightness is what to match.
        float light = 0.3F * event.red + 0.59F * event.green + 0.11F * event.blue;
        float white = Math.min(1, light * 2);
        event.red += (0.78F * white - event.red) * shown;
        event.green += (0.80F * white - event.green) * shown;
        event.blue += (0.84F * white - event.blue) * shown;
    }
}
