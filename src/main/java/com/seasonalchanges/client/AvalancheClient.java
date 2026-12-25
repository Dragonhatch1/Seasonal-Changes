package com.seasonalchanges.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.entity.EntityClientPlayerMP;
import net.minecraft.client.gui.Gui;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraftforge.client.event.RenderGameOverlayEvent;

import org.lwjgl.opengl.GL11;

import com.seasonalchanges.avalanche.AvalancheMessage;
import com.seasonalchanges.avalanche.AvalancheView;
import com.seasonalchanges.avalanche.Burial;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.network.FMLNetworkEvent;

/** What a player feels, hears and sees of avalanches. Movement is worked out on their own computer. */
public class AvalancheClient {

    /** How long a push from the server goes on. */
    private static final int CARRY_TICKS = 10;
    /** What is left of horizontal motion each tick, under the snow and with the legs in it. */
    private static final double BURIED = 0.4;
    private static final double WADING = 0.7;

    /** Ticks the meter stays up without news. */
    private static final int NOISE_TICKS = 20;
    private static final int METER_WIDTH = 60;
    /** The level a slope can hear from, as on the server. */
    private static final int LOUD = 60;
    private static final int LOUDEST_NOISE = 100;

    /** Ticks without news after which an avalanche is forgotten. */
    private static final int SILENT_TICKS = 40;
    /** The crack carries 16 blocks for each 1 of volume. */
    private static final float CRACK_VOLUME = 7;
    /** Moving layers at which the rumble is loudest. */
    private static final float LOUDEST = 2000;
    private static final int SOUND_RETRY_TICKS = 20;
    /** Most new puffs a tick for all slides together: few enough for the 4000 that vanilla keeps. */
    private static final int PUFFS = 80;
    private static final int PUFF_RANGE = 64;

    /** An avalanche under way, as last heard of. */
    private static final class Heard {

        AvalancheMessage news;
        int silent;
        RumbleSound sound;
        int soundWait;
    }

    private final Map<Integer, Heard> slides = new HashMap<Integer, Heard>();
    private final Random random = new Random();
    /** Whether powder is being thrown up near this player, which the blizzard makes room for. */
    private static boolean cloudNear;

    private World world;
    private AvalancheView.Carried carried;
    private int age;
    private AvalancheView.Heard noise;
    private int noiseAge;

    @SubscribeEvent
    public void onDisconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        AvalancheView.reset();
    }

    static boolean cloudNear() {
        return cloudNear;
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;

        Minecraft minecraft = Minecraft.getMinecraft();
        EntityClientPlayerMP player = minecraft.thePlayer;
        if (minecraft.theWorld != world) {
            world = minecraft.theWorld;
            // A push from the last world is not for this one.
            carried = AvalancheView.carried;
            age = CARRY_TICKS;
            forget();
        }
        if (world == null || player == null || minecraft.isGamePaused()) return;

        if (AvalancheView.carried != carried) {
            carried = AvalancheView.carried;
            age = 0;
        } else if (age < CARRY_TICKS) age++;

        if (AvalancheView.noise != noise) {
            noise = AvalancheView.noise;
            noiseAge = 0;
        } else if (noiseAge < NOISE_TICKS) noiseAge++;

        hear(minecraft);
        rumble(minecraft, player);
        powder(minecraft, player);

        if (player.capabilities.isFlying || player.isRiding()) return;
        slow(player);
        // After the slowing, so that a buried player is still dragged along.
        if (carried != null && age < CARRY_TICKS) {
            double[] motion = carried.push(player.motionX, player.motionZ);
            player.motionX = motion[0];
            player.motionZ = motion[1];
        }
    }

    /** The noise meter, above the cold meter beside the hotbar, while there is noise and snow about. */
    @SubscribeEvent
    public void onHud(RenderGameOverlayEvent.Post event) {
        if (event.type != RenderGameOverlayEvent.ElementType.ALL || noise == null
            || noise.noise <= 0
            || noiseAge >= NOISE_TICKS) return;

        int left = event.resolution.getScaledWidth() / 2 + 97;
        int bottom = event.resolution.getScaledHeight() - 23;
        int filled = Math.round(METER_WIDTH * noise.noise / LOUDEST_NOISE);
        int mark = left + METER_WIDTH * LOUD / LOUDEST_NOISE;
        // White while quiet, red once a slope can hear it.
        int colour = noise.noise > LOUD ? 0xFFFF5533 : 0xFFDDDDDD;

        Gui.drawRect(left - 1, bottom - 6, left + METER_WIDTH + 1, bottom + 1, 0xC0000000);
        Gui.drawRect(left, bottom - 5, left + filled, bottom, colour);
        Gui.drawRect(mark, bottom - 6, mark + 1, bottom + 1, 0xFFFFCC00);
        Minecraft.getMinecraft().fontRenderer.drawStringWithShadow("Noise", left, bottom - 16, 0xFFFFFF);
        GL11.glColor4f(1, 1, 1, 1);
    }

    private void slow(EntityClientPlayerMP player) {
        double feet = player.boundingBox.minY;
        double keep = 1;
        if (Burial.buried(world, player.posX, feet + Burial.PLAYER_EYES, player.posZ)) keep = BURIED;
        else if (Burial.wading(world, player.posX, feet, player.posZ)) keep = WADING;
        player.motionX *= keep;
        player.motionZ *= keep;
    }

    /** Takes up what the server has sent. */
    private void hear(Minecraft minecraft) {
        AvalancheMessage news;
        while ((news = AvalancheView.news.poll()) != null) {
            if (news.state() == AvalancheMessage.CRACK) {
                crack(minecraft, "dig.snow", news);
                crack(minecraft, "random.explode", news);
            } else if (news.state() == AvalancheMessage.ENDED) {
                Heard ended = slides.remove(news.id());
                if (ended != null) stop(minecraft, ended);
            } else {
                Heard slide = slides.get(news.id());
                if (slide == null) {
                    slide = new Heard();
                    slides.put(news.id(), slide);
                }
                slide.news = news;
                slide.silent = 0;
            }
        }
        for (Iterator<Heard> all = slides.values()
            .iterator(); all.hasNext();) {
            Heard slide = all.next();
            if (++slide.silent <= SILENT_TICKS) continue;
            stop(minecraft, slide);
            all.remove();
        }
    }

    /** A placeholder until the mod has an avalanche_crack.ogg of its own. */
    private void crack(Minecraft minecraft, String name, AvalancheMessage at) {
        minecraft.getSoundHandler()
            .playSound(
                new PositionedSoundRecord(
                    new ResourceLocation(name),
                    CRACK_VOLUME,
                    0.5F,
                    at.x() + 0.5F,
                    at.y() + 0.5F,
                    at.z() + 0.5F));
    }

    /** One rumble for each slide, from the nearest point of its front. */
    private void rumble(Minecraft minecraft, EntityClientPlayerMP player) {
        for (Heard slide : slides.values()) {
            AvalancheMessage.Point nearest = null;
            double best = Double.MAX_VALUE;
            for (AvalancheMessage.Point point : slide.news.points()) {
                double away = player.getDistanceSq(point.x + 0.5, point.y, point.z + 0.5);
                if (away < best) {
                    best = away;
                    nearest = point;
                }
            }
            if (nearest == null) continue;

            float volume = 0.3F + 0.7F * Math.min(1, slide.news.mass() / LOUDEST);
            if (slide.sound != null) {
                slide.sound.move(nearest.x + 0.5F, nearest.y, nearest.z + 0.5F);
                slide.sound.setVolume(volume);
            }
            if (slide.soundWait > 0) {
                slide.soundWait--;
            } else if (slide.sound == null || !minecraft.getSoundHandler()
                .isSoundPlaying(slide.sound)) {
                    stop(minecraft, slide);
                    // Its first volume sets how far it carries, so the loudness comes with the next tick.
                    slide.sound = new RumbleSound(nearest.x + 0.5F, nearest.y, nearest.z + 0.5F);
                    minecraft.getSoundHandler()
                        .playSound(slide.sound);
                    slide.soundWait = SOUND_RETRY_TICKS;
                }
        }
    }

    private void stop(Minecraft minecraft, Heard slide) {
        if (slide.sound == null) return;
        slide.sound.stop();
        minecraft.getSoundHandler()
            .stopSound(slide.sound);
        slide.sound = null;
    }

    private void forget() {
        for (Heard slide : slides.values()) stop(Minecraft.getMinecraft(), slide);
        slides.clear();
        cloudNear = false;
    }

    /** Throws up powder along the fronts near the player. */
    private void powder(Minecraft minecraft, EntityClientPlayerMP player) {
        List<AvalancheMessage.Point> near = new ArrayList<AvalancheMessage.Point>();
        for (Heard slide : slides.values()) {
            for (AvalancheMessage.Point point : slide.news.points()) {
                if (player.getDistanceSq(point.x + 0.5, point.y, point.z + 0.5) <= PUFF_RANGE * PUFF_RANGE) {
                    near.add(point);
                }
            }
        }
        cloudNear = !near.isEmpty();
        int setting = minecraft.gameSettings.particleSetting;
        int count = setting == 0 ? PUFFS : setting == 1 ? PUFFS / 2 : 0;
        // A small slide throws up less.
        count = Math.min(count, near.size() * 6);

        for (int i = 0; i < count; i++) {
            AvalancheMessage.Point point = near.get(random.nextInt(near.size()));
            double speed = 0.15 + random.nextDouble() * 0.35;
            minecraft.effectRenderer.addEffect(
                new PowderFX(
                    world,
                    point.x + random.nextDouble(),
                    point.y + 0.2 + random.nextDouble() * 1.5,
                    point.z + random.nextDouble(),
                    point.directionX * speed + random.nextGaussian() * 0.05,
                    0.05 + random.nextDouble() * 0.25,
                    point.directionZ * speed + random.nextGaussian() * 0.05));
        }
    }
}
