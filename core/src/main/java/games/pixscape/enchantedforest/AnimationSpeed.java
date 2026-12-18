package games.pixscape.enchantedforest;

/** Movement and clip playback multipliers. 1f = authored speed, 2f = twice as fast. */
final class AnimationSpeed {
    private static final float GLOBAL = 1f;
    static final float MAGE = scaled(2f);
    static final float MONSTERS = scaled(1.5f); // Includes spiders.
    static final float FLYING_CREATURES = scaled(1f);

    private static float scaled(float multiplier) {
        float rate = GLOBAL * multiplier;
        if (!(rate > 0) || Float.isInfinite(rate))
            throw new IllegalArgumentException("Animation speed must be positive and finite");
        return rate;
    }

    private AnimationSpeed() {}
}
