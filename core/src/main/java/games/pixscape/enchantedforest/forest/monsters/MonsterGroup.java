package games.pixscape.enchantedforest.forest.monsters;

import games.pixscape.enchantedforest.forest.mage.MageController;
import games.pixscape.enchantedforest.forest.mage.MageEffects;
import games.pixscape.enchantedforest.forest.terrain.ForestBounds;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.tools.events.EventBus;

import java.util.Random;

/** Alternating monster/spider actors, one scene-owned schedule and one spell listener. */
public final class MonsterGroup implements MageEffects.SpellListener {
    static final int COUNT = 8;
    static final float SPAWN_INTERVAL = MonsterBrain.SPAWN_DELAY, MIN_SIZE = .9f, MAX_SIZE = 1.1f;
    final MonsterController[] monsters = new MonsterController[COUNT];
    private final MageEffects effects;
    private final MageController mage;
    private float remaining = SPAWN_INTERVAL;
    private boolean disposed;
    int spawned; // Scheduled successes, including actors that have since disappeared.
    // Each slot can disappear only once, even if all finish on the same step.
    private final EventBus events = new EventBus(COUNT);
    private final EventBus.PointChannel disappearances = events.points(COUNT);

    // One pending strike for the current step. Slots are fixed even if traversal changes.
    private int attackerSlot;
    private float nearestDistance2, strikeX, strikeY;

    /** Listen for final ground positions until unsubscribed or this visit ends. */
    public EventBus.Subscription onDisappearance(EventBus.PointListener listener) {
        if (disposed) throw new IllegalStateException("Monster group disposed");
        return disappearances.subscribe(listener);
    }

    void disappeared(float x, float y) {
        disappearances.publish(x, y);
    }

    MonsterGroup(PixscapeEngine engine, MageController mage, ForestBounds background) {
        this(engine, mage, background, new Random());
    }

    public MonsterGroup(PixscapeEngine engine, MageController mage, ForestBounds background, Random random) {
        effects = mage.effects();
        this.mage = mage;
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
            monsters[i] = new MonsterController(engine, mage, background, this, i, size, sides[i], type);
        }
        effects.setSpellListener(this);
    }

    public void update(float dt) {
        if (disposed) return;
        if (!mage.actor().exists()) {
            dispose();
            return;
        }
        if (dt <= 0) return;

        // Keep the mage's attack windows intact until every target has resolved its contacts.
        attackerSlot = COUNT;
        nearestDistance2 = Float.POSITIVE_INFINITY;
        for (int i = 0; i < spawned; i++) monsters[i].update(dt);
        if (attackerSlot != COUNT) mage.receiveHit(strikeX, strikeY);
        tryNextSpawn(dt);

        // Deliver after the actors have been released, before this step's pickup sweep.
        events.flush();
    }

    void considerStrike(int slot, float dx, float dy) {
        float distance2 = dx * dx + dy * dy;
        if (distance2 < nearestDistance2 || (distance2 == nearestDistance2 && slot < attackerSlot)) {
            nearestDistance2 = distance2;
            attackerSlot = slot;
            strikeX = dx;
            strikeY = dy;
        }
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

    public void dispose() {
        if (disposed) return;
        // clear rejects disposal from a listener before any visit state changes.
        events.clear();
        disposed = true;
        effects.setSpellListener(null);
        for (MonsterController monster : monsters) monster.dispose();
    }
}
