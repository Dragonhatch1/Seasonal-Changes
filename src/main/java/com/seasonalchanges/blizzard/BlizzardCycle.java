package com.seasonalchanges.blizzard;

/**
 * The phases of a blizzard and how strong it is in each: it builds from 0 to 1, holds at 1, then fades back to 0. Plain
 * Java with no Minecraft classes, so it can be tested on its own.
 */
public class BlizzardCycle {

    public enum Phase {
        IDLE,
        BUILDING,
        PEAK,
        FADING
    }

    private final int buildTicks;
    private final int fadeTicks;

    private Phase phase = Phase.IDLE;
    /** Ticks left in the current phase. */
    private int ticksLeft;
    /** How long this storm holds at full strength. */
    private int peakTicks;

    public BlizzardCycle(int buildTicks, int fadeTicks) {
        this.buildTicks = Math.max(1, buildTicks);
        this.fadeTicks = Math.max(1, fadeTicks);
    }

    public Phase phase() {
        return phase;
    }

    public boolean active() {
        return phase != Phase.IDLE;
    }

    public int ticksLeft() {
        return ticksLeft;
    }

    public int peakTicks() {
        return peakTicks;
    }

    /** Ticks until the storm is over, if nothing ends it early. */
    public int totalTicksLeft() {
        switch (phase) {
            case BUILDING:
                return ticksLeft + peakTicks + fadeTicks;
            case PEAK:
                return ticksLeft + fadeTicks;
            case FADING:
                return ticksLeft;
            default:
                return 0;
        }
    }

    /** Puts back a saved storm. */
    public void restore(Phase savedPhase, int savedTicksLeft, int savedPeakTicks) {
        phase = savedTicksLeft > 0 ? savedPhase : Phase.IDLE;
        ticksLeft = phase == Phase.IDLE ? 0 : savedTicksLeft;
        peakTicks = savedPeakTicks;
    }

    /** Starts a storm holding at full strength this long. A storm under way builds up again from where it is. */
    public void start(int newPeakTicks) {
        float from = intensity();
        peakTicks = Math.max(1, newPeakTicks);
        phase = Phase.BUILDING;
        ticksLeft = Math.round((1 - from) * buildTicks);
        if (ticksLeft <= 0) {
            phase = Phase.PEAK;
            ticksLeft = peakTicks;
        }
    }

    /** Fades out from the current strength. */
    public void end() {
        if (phase != Phase.BUILDING && phase != Phase.PEAK) return;
        ticksLeft = Math.round(intensity() * fadeTicks);
        phase = ticksLeft > 0 ? Phase.FADING : Phase.IDLE;
    }

    /** Stops at once, with no fade. */
    public void clear() {
        phase = Phase.IDLE;
        ticksLeft = 0;
    }

    /** Moves on one tick. Returns whether the phase changed. */
    public boolean tick() {
        if (phase == Phase.IDLE || --ticksLeft > 0) return false;
        switch (phase) {
            case BUILDING:
                phase = Phase.PEAK;
                ticksLeft = peakTicks;
                break;
            case PEAK:
                phase = Phase.FADING;
                ticksLeft = fadeTicks;
                break;
            default:
                clear();
        }
        return true;
    }

    /** Strength from 0 to 1. */
    public float intensity() {
        return intensityIn(0);
    }

    /** The strength this many ticks from now, if nothing ends the storm early. */
    public float intensityIn(int ahead) {
        float value;
        switch (phase) {
            case BUILDING:
                int intoPeak = ahead - ticksLeft;
                if (intoPeak < 0) value = 1 - (ticksLeft - ahead) / (float) buildTicks;
                else value = intoPeak <= peakTicks ? 1 : 1 - (intoPeak - peakTicks) / (float) fadeTicks;
                break;
            case PEAK:
                value = ahead <= ticksLeft ? 1 : 1 - (ahead - ticksLeft) / (float) fadeTicks;
                break;
            case FADING:
                value = (ticksLeft - ahead) / (float) fadeTicks;
                break;
            default:
                value = 0;
        }
        return Math.max(0, Math.min(1, value));
    }
}
