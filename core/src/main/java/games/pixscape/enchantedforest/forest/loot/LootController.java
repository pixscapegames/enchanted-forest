package games.pixscape.enchantedforest.forest.loot;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import games.pixscape.enchantedforest.scene.GameProgress;
import games.pixscape.runtime.api.Arc;
import games.pixscape.runtime.api.AssetRegionRef;
import games.pixscape.runtime.api.CoordinatesAPI;
import games.pixscape.runtime.api.PixscapeAPI;
import games.pixscape.runtime.api.Quad;
import games.pixscape.runtime.api.ScreenBatch;
import games.pixscape.runtime.api.WorldBatch;
import games.pixscape.runtime.particle.ParticleEffect;
import games.pixscape.runtime.particle.ParticleEmitter;
import games.pixscape.runtime.particle.ParticleEmitter.Particle;

/** One manually simulated pile. Only update advances time and credits arrivals. */
public final class LootController {
    public enum State { APPEARING, WAITING, COLLECTING, DONE }
    static final int ITEM_COUNT = 20;

    private static final float SETTLE_SECONDS = .85f;
    private static final float FALL_SECONDS = .50f;
    private static final float TOSS_SECONDS = .90f, GIFT_REST_SECONDS = .25f;
    private static final float STAGGER_SECONDS = .025f;
    private static final Arc COLLECTION_ARC = Arc.proportional(.20f, 90f);
    private static final float FLIGHT_SECONDS = .65f;

    // This one-shot effect never recycles a slot during the settling window.
    private static final class Item {
        float groundX, groundY, shiftX, height;
        AssetRegionRef image;
        final Quad worldQuad = new Quad();
        final float delay;
        boolean positioned, airborne;

        Item(int index) { delay = index * STAGGER_SECONDS; }

        void fall(float age) {
            float t = Math.min(1f, age / FALL_SECONDS);
            height = 150f * (1f - t * t);
        }

        void toss(Vector2 hand, float age) {
            float t = Math.min(1f, age / TOSS_SECONDS);
            shiftX = (hand.x - groundX) * (1 - t);
            height = (hand.y - groundY) * (1 - t * t) + 280f * t * (1 - t);
            airborne = t < 1;
        }
    }

    final LootKind kind;
    final float worldX, worldY, radiusX, radiusY;
    private final PixscapeAPI api;
    private final Item[] items;
    private final Vector2[] hands;
    private final Vector2 point = new Vector2();
    private final float[] vertices = new float[Quad.FLOATS];
    private final Quad screen = new Quad();
    private ParticleEffect effect;
    private ParticleEmitter emitter;
    private State state = State.APPEARING;
    private float appearTime, flightTime;
    private float launchAge, restRemaining;
    private GameProgress recipient;
    private int nextArrival;

    LootController(PixscapeAPI api, float x, float y) {
        this(api, LootKind.GOLD, x, y, null, null, -1);
    }

    LootController(PixscapeAPI api, Vector2 landing, Vector2 left, Vector2 right, float age) {
        this(api, LootKind.DIAMOND, landing.x, landing.y, left, right, age);
    }

    private LootController(PixscapeAPI api, LootKind kind, float x, float y, Vector2 left, Vector2 right, float launchAge) {
        this.api = api;
        this.kind = kind;
        hands = left == null ? null : new Vector2[]{new Vector2(left), new Vector2(right)};
        this.launchAge = launchAge;
        worldX = x;
        worldY = y;
        effect = api.particles().copyPrepared(kind.effect);
        try {
            if (effect.getEmitters().size != 1) {
                throw new IllegalArgumentException("Expected a single loot emitter in " + kind.effect);
            }
            emitter = effect.getEmitters().first();
            if (emitter.getMaxParticleCount() != ITEM_COUNT || emitter.getLife().getHighMin() < 2000) {
                throw new IllegalArgumentException("Expected twenty long-lived slots in " + kind.effect);
            }
            emitter.preAllocateParticles();
            items = new Item[ITEM_COUNT];
            for (int i = 0; i < items.length; i++) {
                items[i] = new Item(i);
            }
            radiusX = emitter.getSpawnWidth().getHighMax() * .5f;
            radiusY = emitter.getSpawnHeight().getHighMax() * .5f;
            emitter.getVelocity().setActive(false);
            emitter.getWind().setActive(false);
            emitter.getGravity().setActive(false);
            emitter.setAttached(false);
            emitter.setContinuous(false);
            if (kind == LootKind.DIAMOND) {
                // Stagger the twenty native slots on this private effect copy only.
                emitter.getEmission().setHigh(48f);
                emitter.getDuration().setLow(500f);
            }
            effect.setPosition(x, y);
            effect.start();
        } catch (RuntimeException | Error failure) {
            releaseEffect();
            throw failure;
        }
    }

    public State getState() { return state; }
    public boolean isComplete() { return state == State.DONE; }
    boolean isCollectionRequested() { return recipient != null; }

    // A crossing reserves the pile even while the last items are airborne.
    void requestCollection(GameProgress progress) {
        recipient = progress;
    }

    void update(float delta, boolean hasTarget) {
        if (delta < 0 || !Float.isFinite(delta)) throw new IllegalArgumentException("Invalid delta");
        if (delta == 0 || state == State.DONE) return;

        if (state == State.APPEARING) {
            // The first toss starts at the dance cue, partway through this step.
            advanceDrop(launchAge >= 0 ? launchAge : delta, hasTarget);
            launchAge = -1;
            return;
        }
        if (state == State.WAITING) {
            float rest = Math.min(delta, restRemaining);
            restRemaining -= rest;
            if (!canCollect(hasTarget)) return;
            startCollection();
            delta -= rest;
        }
        if (hasTarget) advanceFlight(delta);
    }

    private boolean canCollect(boolean hasTarget) {
        return recipient != null && hasTarget && restRemaining == 0;
    }

    private void advanceDrop(float delta, boolean hasTarget) {
        boolean gift = kind == LootKind.DIAMOND;
        float remaining = gift ? delta : Math.min(delta, SETTLE_SECONDS - appearTime);
        while (remaining > .000001f) {
            float step = Math.min(remaining, 1f / 120f);
            effect.update(step);
            boolean landed = updateFall();
            remaining -= step;
            appearTime += step;
            boolean settled = gift ? landed : appearTime >= SETTLE_SECONDS - .00001f;
            if (!settled) continue;

            settle(gift ? Math.max(0, GIFT_REST_SECONDS - remaining) : 0, hasTarget);
            return;
        }
    }

    private void settle(float rest, boolean hasTarget) {
        state = State.WAITING;
        restRemaining = rest;
        // Capture the settled quads now. The flight clock starts on the next step.
        if (canCollect(hasTarget)) startCollection();
    }

    private void advanceFlight(float delta) {
        flightTime += delta;
        // Every item takes the same time and launches in index order.
        while (nextArrival < items.length && flightTime - items[nextArrival].delay >= FLIGHT_SECONDS) {
            if (kind == LootKind.GOLD) recipient.collectGold();
            else recipient.collectDiamond();
            nextArrival++;
        }
        if (nextArrival == items.length) cancel();
    }

    private boolean updateFall() {
        boolean landed = emitter.getActiveCount() == items.length;
        for (int i = 0; i < items.length; i++) {
            if (!emitter.getActiveArray()[i]) { continue; }
            Particle p = emitter.getParticles()[i];
            Item item = items[i];
            if (!item.positioned) {
                item.positioned = true;
                item.groundX = p.getX() + p.getWidth() * .5f;
                item.groundY = p.getY() + p.getHeight() * .5f;
            }
            float age = api.particles().ageMillis(p) / 1000f;
            if (kind == LootKind.GOLD) item.fall(age);
            else item.toss(hands[i % 2], age);
            if (item.airborne) landed = false;
            p.setCenter(item.groundX + item.shiftX, item.groundY + item.height);
        }
        return landed;
    }

    // Both producers read the same actor-space trajectory. Reproject from scratch every frame.
    void positionForLayer(float offsetX, float offsetY, float airX, float airY) {
        if (emitter == null) { return; }
        for (int i = 0; i < items.length; i++) {
            if (emitter.getActiveArray()[i]) {
                Item item = items[i];
                emitter.getParticles()[i].setCenter(item.groundX + item.shiftX + (item.airborne ? airX : offsetX),
                    item.groundY + item.height + (item.airborne ? airY : offsetY));
            }
        }
    }

    void drawWorld(WorldBatch batch, boolean air) {
        if (emitter == null) { return; }
        for (int i = 0; i < items.length; i++) {
            if (emitter.getActiveArray()[i] && air == items[i].airborne) {
                batch.draw(emitter.getParticles()[i]);
            }
        }
    }

    private void startCollection() {
        try {
            if (emitter.getActiveCount() != items.length) {
                throw new IllegalStateException("Incomplete pile for " + kind.effect);
            }
            positionForLayer(0, 0, 0, 0);
            for (int i = 0; i < items.length; i++) {
                Item item = items[i];
                item.image = api.particles().copyQuad(emitter.getParticles()[i], item.worldQuad);
            }
            state = State.COLLECTING;
        } catch (RuntimeException | Error failure) {
            cancel();
            throw failure;
        }
        releaseEffect();
    }

    // Keep the drop site in world space. Only the scratch quad follows this frame's
    // camera, so items waiting for their turn stay on the ground as the mage walks away.
    private boolean project(Item item, int layer, CoordinatesAPI coordinates) {
        item.worldQuad.copyVertices(vertices, 0);
        for (int i = 0; i < Quad.FLOATS; i += Quad.VERTEX_SIZE) {
            if (!coordinates.worldToHud(layer, vertices[i], vertices[i + 1], point)) {
                return false;
            }
            vertices[i] = point.x;
            vertices[i + 1] = point.y;
        }
        float x = (vertices[0] + vertices[2 * Quad.VERTEX_SIZE]) * .5f;
        float y = (vertices[1] + vertices[2 * Quad.VERTEX_SIZE + 1]) * .5f;
        screen.setVertices(vertices, 0).setOrigin(x, y);
        return true;
    }

    void drawHud(ScreenBatch batch, int actorLayer, CoordinatesAPI coordinates, Vector2 target) {
        if (state != State.COLLECTING) { return; }
        for (int index = nextArrival; index < items.length; index++) {
            Item item = items[index];
            if (!project(item, actorLayer, coordinates)) {
                return;
            }
            if (!item.image.isCurrent()) {
                item.image = api.assets().region(item.image.assetId(), item.image.frameIndex());
            }
            float startX = screen.getOriginX();
            float startY = screen.getOriginY();
            float t = MathUtils.clamp((flightTime - item.delay) / FLIGHT_SECONDS, 0, 1);
            float u = t * t;
            COLLECTION_ARC.sample(startX, startY, target.x, target.y, u, point);
            float shrink = 1f - .8f * MathUtils.clamp((t - .65f) / .35f, 0, 1);
            screen.setOriginBasedPosition(point.x, point.y).setScale(shrink).setRotation(220f * u);
            screen.copyVertices(vertices, 0);
            for (int i = 0; i < Quad.FLOATS; i += Quad.VERTEX_SIZE) {
                if (!coordinates.hudToScreen(vertices[i], vertices[i + 1], point)) {
                    return;
                }
                vertices[i] = point.x;
                vertices[i + 1] = point.y;
            }
            batch.setAlpha(1f - MathUtils.clamp((t - .85f) / .15f, 0, 1));
            batch.draw(item.image, screen.setVertices(vertices, 0));
        }
    }

    private void releaseEffect() {
        if (effect == null) { return; }
        api.particles().releaseCopy(effect);
        emitter = null;
        effect = null;
    }

    public void cancel() {
        state = State.DONE;
        recipient = null;
        releaseEffect();
    }
}
