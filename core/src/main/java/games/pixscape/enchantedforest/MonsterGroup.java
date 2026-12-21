package games.pixscape.enchantedforest;

import java.util.Random;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.engine.PixscapeEngine;

/** Alternating monster/spider actors, one scene-owned schedule and one spell listener. */
final class MonsterGroup implements MageEffects.SpellListener {
    static final int COUNT = 8;
    static final float SPAWN_INTERVAL = MonsterBrain.SPAWN_DELAY, MIN_SIZE = .9f, MAX_SIZE = 1.1f;
    final MonsterController[] monsters = new MonsterController[COUNT];
    private final MageEffects effects;
    private final EntityRef mage;
    private float remaining = SPAWN_INTERVAL;
    private boolean disposed;
    int spawned; // Scheduled successes, including actors that have since disappeared.
    private GoldLootSystem loot;
    void setLoot(GoldLootSystem loot) { this.loot = loot; }
    void disappeared(float x, float y) {
        if (loot != null) { loot.drop(x, y); }
    }

    MonsterGroup(PixscapeEngine engine, MageController mage, ForestBounds background) {
        this(engine, mage, background, new Random());
    }

    MonsterGroup(PixscapeEngine engine, MageController mage, ForestBounds background, Random random) {
        effects = mage.effects();
        this.mage = mage.actor();
        MonsterController.removePreviews(engine);
        int[] sides = new int[COUNT], sizes = new int[COUNT];
        for (int i = 0; i < COUNT; i++) { sides[i] = i % 4; sizes[i] = i; }
        for (int i = COUNT - 1; i > 0; i--) {
            int j = random.nextInt(i + 1), value = sides[i]; sides[i] = sides[j]; sides[j] = value;
            j = random.nextInt(i + 1); value = sizes[i]; sizes[i] = sizes[j]; sizes[j] = value;
        }
        PreparedMonster monster = new PreparedMonster(engine, MonsterKind.MONSTER);
        PreparedMonster spider = new PreparedMonster(engine, MonsterKind.SPIDER);
        for (int i = 0; i < COUNT; i++) {
            float size = MIN_SIZE + (MAX_SIZE - MIN_SIZE) * sizes[i] / (COUNT - 1);
            PreparedMonster type = i % 2 == 0 ? monster : spider;
            monsters[i] = new MonsterController(engine, mage, background, this, size, sides[i], type);
        }
        effects.setSpellListener(this);
    }

    void update(float dt) {
        if (disposed) return;
        if (!mage.exists()) {
            dispose();
            return;
        }
        if (dt <= 0) return;
        // Slot order determines which attack can interrupt the mage first.
        for (int i = 0; i < spawned; i++) monsters[i].update(dt);
        tryNextSpawn(dt);
    }

    private void tryNextSpawn(float dt) {
        if (spawned == COUNT) return;
        remaining -= dt;
        if (remaining > 0) return;
        // A stalled frame or failed placement must never cause a burst of arrivals.
        if (monsters[spawned].spawnNow()) {
            spawned++;
            remaining = SPAWN_INTERVAL;
        } else {
            remaining = MonsterBrain.RETRY_SECONDS;
        }
    }

    boolean canSpawn(MonsterController candidate, float x, float y) {
        for (int i = 0; i < spawned; i++) {
            MonsterController other = monsters[i];
            if (Math.hypot(x - other.spawnX, y - other.spawnY) < 160) return false;
            if (other.instance() != null && Math.hypot(x - other.brain.x, y - other.brain.y)
                    < candidate.groundRadius() + other.groundRadius() + 40) return false;
        }
        return true;
    }

    @Override public void emitted(float x, float y, boolean left, float ageWithinUpdate) {
        if (disposed) return;
        for (int i = 0; i < spawned; i++) {
            MonsterController actor = monsters[i];
            if (actor.instance() != null) actor.emitted(x, y, left, ageWithinUpdate);
        }
    }

    void dispose() {
        if (disposed) return;
        disposed = true;
        effects.setSpellListener(null);
        for (MonsterController monster : monsters) monster.dispose();
        loot = null;
    }
}
