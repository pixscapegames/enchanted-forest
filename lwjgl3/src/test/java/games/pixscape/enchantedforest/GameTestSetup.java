package games.pixscape.enchantedforest;

import games.pixscape.runtime.engine.PixscapeEngine;

/** Run the same engine-wide reservations as the platform launchers. */
public final class GameTestSetup {
    private GameTestSetup() {}

    public static void configure(PixscapeEngine engine) {
        EnchantedForestGame.configureReserves(engine);
    }
}
