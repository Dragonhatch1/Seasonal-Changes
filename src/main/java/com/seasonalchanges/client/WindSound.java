package com.seasonalchanges.client;

import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.MovingSound;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;

/** The looping howl of the wind. A placeholder sound until the mod has a wind.ogg of its own. */
public class WindSound extends MovingSound {

    private final Entity listener;

    WindSound(Entity listener, float volume) {
        super(new ResourceLocation("minecraft:minecart.inside"));
        this.listener = listener;
        this.volume = volume;
        field_147663_c = 0.5F; // Pitch.
        field_147666_i = ISound.AttenuationType.NONE;
        repeat = true;
        field_147665_h = 0;
        follow();
    }

    boolean follows(Entity entity) {
        return listener == entity;
    }

    void setVolume(float newVolume) {
        volume = newVolume;
    }

    void stop() {
        donePlaying = true;
    }

    @Override
    public void update() {
        follow();
    }

    private void follow() {
        xPosF = (float) listener.posX;
        yPosF = (float) listener.posY;
        zPosF = (float) listener.posZ;
    }
}
