package games.pixscape.enchantedforest.forest.loot;

import com.badlogic.gdx.utils.Array;
import games.pixscape.runtime.engine.PixscapeEngine;

import java.util.function.LongSupplier;

/** Observe individual deposits without exposing the live list to game code. */
public final class LootChecks {
    private LootChecks() {}

    public static Array<LootController> piles(LootSystem loot) { return loot.piles; }
    public static float x(LootController pile) { return pile.worldX; }
    public static float y(LootController pile) { return pile.worldY; }
    public static LootKind kind(LootController pile) { return pile.kind; }
    public static float radiusX(LootController pile) { return pile.radiusX; }
    public static float radiusY(LootController pile) { return pile.radiusY; }
    public static boolean requested(LootController pile) { return pile.isCollectionRequested(); }

    public static void advanceRetired(LootController pile) {
        if (!pile.isComplete()) throw new AssertionError("Live pile from a retired World");
        pile.update(2, true);
    }

    public static void checkFall(PixscapeEngine engine, float dt, LongSupplier bytes) {
        for (int i = 0; i < 200; i++) {
            LootController pile = new LootController(engine.api(), 100, 100);
            long start = bytes.getAsLong();
            for (int step = 0; step < 60; step++) {
                pile.update(dt, true);
            }
            long allocated = bytes.getAsLong() - start;
            if (pile.getState() != LootController.State.WAITING || (i >= 190 && allocated != 0)) {
                throw new AssertionError("Falling loot allocated " + allocated + " bytes");
            }
            pile.cancel();
        }
        System.out.println("Falling loot: 10 x 60 frames at zero bytes");
    }
}
