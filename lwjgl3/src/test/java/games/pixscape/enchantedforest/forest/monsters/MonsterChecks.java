package games.pixscape.enchantedforest.forest.monsters;

import games.pixscape.enchantedforest.forest.animation.AnimationSpeed;
import games.pixscape.enchantedforest.forest.mage.MageController;
import games.pixscape.enchantedforest.forest.terrain.ForestBounds;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.component.spatial.SpatialFootprintComponent;
import games.pixscape.runtime.engine.PixscapeEngine;

import java.util.Random;

/** Exercise the solo controller and seed individual actors in recorded group runs. */
public final class MonsterChecks {
    private MonsterChecks() {}

    public static void removePreviews(PixscapeEngine engine) { MonsterController.removePreviews(engine); }

    public static void seed(MonsterGroup group, long seed) throws ReflectiveOperationException {
        java.lang.reflect.Field search = MonsterController.class.getDeclaredField("spawnSearch");
        java.lang.reflect.Field random = MonsterSpawn.class.getDeclaredField("random");
        search.setAccessible(true);
        random.setAccessible(true);
        for (MonsterController actor : group.monsters) {
            actor.brain.attackRandom.setSeed(seed++);
            ((Random) random.get(search.get(actor))).setSeed(seed++);
        }
    }

    public static int spawned(MonsterGroup group) { return group.spawned; }

    public static void checkSpeed(PixscapeEngine engine, MageController mage, EntityRef actor, ForestBounds terrain) {
        MonsterController enemy = new MonsterController(engine, mage, terrain);
        enemy.update(MonsterBrain.SPAWN_DELAY - .01f);
        near(enemy.spawnCount, 0, "spawn timer");
        enemy.update(.02f);
        near(enemy.spawnCount, 1, "spawn after four seconds");
        SpatialFootprintComponent foot = engine.getWorld().getMapper(SpatialFootprintComponent.class).get(actor.entityId());
        enemy.brain.x = mage.transform().x() + foot.localOffsetXPx + 450;
        enemy.brain.y = mage.transform().y() + foot.localOffsetYPx;
        enemy.update(2f / AnimationSpeed.monsters());
        enemy.update(.25f / AnimationSpeed.monsters());
        near(enemy.brain.movedX, -MonsterBrain.SPEED * .25f, "monster stride");
        near(enemy.visual().animation().stateTime(), .25f, "monster playback");
        enemy.dispose();
    }

    private static void near(float actual, float expected, String message) {
        if (!(Math.abs(actual - expected) < .001f))
            throw new AssertionError(message + ": expected " + expected + ", got " + actual);
    }
}
