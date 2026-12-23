package com.seasonalchanges.client;

import net.minecraft.client.audio.MovingSound;
import net.minecraft.util.ResourceLocation;

/** The looping rumble of one avalanche. A placeholder sound until the mod has an avalanche_rumble.ogg of its own. */
public class RumbleSound extends MovingSound {

    /**
     * Vanilla fixes how far a sound carries, 16 blocks for each 1 of volume, when it starts to play. Afterwards volume
     * only counts up to 1.
     */
    private static final float CARRY = 8;

    RumbleSound(float x, float y, float z) {
        super(new ResourceLocation("minecraft:minecart.inside"));
        volume = CARRY;
        field_147663_c = 0.5F; // Pitch.
        repeat = true;
        field_147665_h = 0;
        move(x, y, z);
    }

    void move(float x, float y, float z) {
        xPosF = x;
        yPosF = y;
        zPosF = z;
    }

    void setVolume(float newVolume) {
        volume = newVolume;
    }

    void stop() {
        donePlaying = true;
    }

    @Override
    public void update() {}
}
