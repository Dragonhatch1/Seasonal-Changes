package com.seasonalchanges.water;

/** The view of the world used by {@link WaterFlow}. */
public interface WaterGrid {

    /** The flow rule behind a change, for statistics. */
    enum Cause {
        FALL,
        DRAIN,
        SHARE,
        LEVEL,
        /** The sea filling land beside it, or being brought to a changed level. */
        SEA,
        OTHER
    }

    /** Units of water at a position: 0 if water could enter it, -1 if it is blocked. */
    int amount(int x, int y, int z);

    void setAmount(int x, int y, int z, int amount);

    /** The least water that may enter an empty position. Higher than 1 where a shallow film must not wash away. */
    default int minimumEntry(int x, int y, int z) {
        return 1;
    }

    /**
     * Tells of thin water that moved in one go past the blocks between: straight down, or level across a film. For show
     * only.
     */
    default void jumped(int fromX, int fromY, int fromZ, int toX, int toY, int toZ) {}

    /** Names the flow rule that the following changes belong to. */
    default void cause(Cause cause) {}
}
