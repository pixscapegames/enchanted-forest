package games.pixscape.enchantedforest.forest.animation;

/** Movement and clip playback multipliers. 1f = authored speed, 2f = twice as fast. */
public final class AnimationSpeed {
    private static final float GLOBAL = 1f;
    private static final float MAGE = scaled(2f);
    private static final float MONSTERS = scaled(1.5f); // Includes spiders.
    private static final float FLYING_CREATURES = scaled(1f);

    public static float mage() { return MAGE; }
    public static float monsters() { return MONSTERS; }
    public static float flyingCreatures() { return FLYING_CREATURES; }

    private static float scaled(float multiplier) {
        float rate = GLOBAL * multiplier;
        if (!(rate > 0) || Float.isInfinite(rate))
            throw new IllegalArgumentException("Animation speed must be positive and finite");
        return rate;
    }

    private AnimationSpeed() {}
}
