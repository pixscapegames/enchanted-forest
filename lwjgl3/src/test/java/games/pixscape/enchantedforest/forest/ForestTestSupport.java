package games.pixscape.enchantedforest.forest;

import games.pixscape.enchantedforest.forest.mage.MagePose;
import games.pixscape.enchantedforest.forest.terrain.ForestBounds;
import games.pixscape.runtime.api.CameraAPI;
import games.pixscape.runtime.engine.PixscapeEngine;

import java.util.Random;

/** Start the real visit with deterministic flight and spawn seeds. */
public final class ForestTestSupport {
    private ForestTestSupport() {}

    public static String sceneName() { return ForestScene.NAME; }

    /** Standalone feature tests load individual actors without entering ForestScene. */
    public static CameraAPI follow(PixscapeEngine engine, ForestBounds terrain, MagePose mage) {
        return engine.api().camera().follow(mage)
            .bounds(terrain.minX(), terrain.minY(), terrain.maxX(), terrain.maxY())
            .zoom(terrain.zoomFor(engine.getCamera().viewportWidth, engine.getCamera().viewportHeight));
    }

    public static void populate(ForestScene forest, long seed) {
        forest.populate(seed, new Random(seed));
    }
}
