package games.pixscape.enchantedforest.forest;

import java.util.Random;

/** Start the real visit with deterministic flight and spawn seeds. */
public final class ForestTestSupport {
    private ForestTestSupport() {}

    public static String sceneName() { return ForestScene.NAME; }

    public static void populate(ForestScene forest, long seed) {
        forest.populate(seed, new Random(seed));
    }
}
