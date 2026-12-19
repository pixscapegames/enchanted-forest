package games.pixscape.enchantedforest;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.viewport.Viewport;
import games.pixscape.runtime.api.AssetRegionRef;
import games.pixscape.runtime.api.PixscapeAPI;
import games.pixscape.runtime.api.Quad;
import games.pixscape.runtime.api.ScreenBatch;
import games.pixscape.runtime.api.WorldBatch;
import games.pixscape.runtime.particle.ParticleEffect;
import games.pixscape.runtime.particle.ParticleEmitter;
import games.pixscape.runtime.particle.ParticleEmitter.Particle;

/** One manually simulated pile. Only update advances time and credits arrivals. */
public final class GoldLootController {
    public enum State { APPEARING, WAITING, COLLECTING, DONE }
    public interface OnPoints { void arrived(int points); }

    private static final float SETTLE_SECONDS = .85f;
    private static final float FALL_SECONDS = .50f;
    private static final float TOSS_SECONDS = .90f, GIFT_REST_SECONDS = .25f;
    private static final float STAGGER_SECONDS = .025f;
    private static final float FLIGHT_SECONDS = .65f;

    // This one-shot effect never recycles a slot during the settling window.
    private static final class Coin {
        float groundX, groundY, shiftX, height;
        AssetRegionRef image;
        final Quad worldQuad = new Quad();
        float delay;
        boolean positioned, airborne, arrived;
    }

    final LootKind kind;
    final float worldX, worldY, radiusX, radiusY;
    private final PixscapeAPI api;
    private final Coin[] coins;
    private final Vector2[] hands;
    private final Vector2 point = new Vector2();
    private final float[] vertices = new float[Quad.FLOATS];
    private final Quad screen = new Quad();
    private ParticleEffect effect;
    private ParticleEmitter emitter;
    private State state = State.APPEARING;
    private float appearTime, flightTime;
    private float launchAge, restRemaining;
    private OnPoints credit;

    GoldLootController(PixscapeAPI api, float x, float y) {
        this(api, LootKind.GOLD, x, y, null, null, -1);
    }

    GoldLootController(PixscapeAPI api, LootKind kind, float x, float y, Vector2 left, Vector2 right, float launchAge) {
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
            if (emitter.getMaxParticleCount() != GoldLootSystem.COINS || emitter.getLife().getHighMin() < 2000) {
                throw new IllegalArgumentException("Expected twenty long-lived slots in " + kind.effect);
            }
            emitter.preAllocateParticles();
            coins = new Coin[GoldLootSystem.COINS];
            for (int i = 0; i < coins.length; i++) {
                coins[i] = new Coin();
            }
            radiusX = emitter.getSpawnWidth().getHighMax() * .5f;
            radiusY = emitter.getSpawnHeight().getHighMax() * .5f;
            emitter.getVelocity().setActive(false);
            emitter.getWind().setActive(false);
            emitter.getGravity().setActive(false);
            emitter.setAttached(false);
            emitter.setContinuous(false);
            if (hands != null) {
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
    boolean isCollectionRequested() { return credit != null; }

    void collect(OnPoints callback) {
        if (credit != null || state == State.DONE) { return; }
        // A swept contact reserves the pile even while the last items are airborne.
        credit = callback;
    }

    void update(float delta, boolean hasTarget) {
        if (delta < 0 || !Float.isFinite(delta)) { throw new IllegalArgumentException("Invalid delta"); }
        if (delta == 0) { return; }
        if (launchAge >= 0) {
            // The dance cue may have occurred partway through this update.
            delta = launchAge;
            launchAge = -1;
        }
        if (state == State.APPEARING) {
            float remaining = hands == null ? Math.min(delta, SETTLE_SECONDS - appearTime) : delta;
            while (remaining > .000001f) {
                float step = Math.min(remaining, 1f / 120f);
                effect.update(step);
                boolean landed = updateFall();
                remaining -= step;
                appearTime += step;
                if (hands == null ? appearTime >= SETTLE_SECONDS - .00001f : landed) {
                    state = State.WAITING;
                    if (hands != null) restRemaining = Math.max(0, GIFT_REST_SECONDS - remaining);
                    if (credit != null && hasTarget && restRemaining == 0) startCollection();
                    break;
                }
            }
            return;
        }
        if (state == State.WAITING) {
            float rest = Math.min(delta, restRemaining);
            restRemaining -= rest;
            if (credit == null || !hasTarget || restRemaining > 0) return;
            startCollection();
            delta -= rest;
        }
        // A missing counter suspends only flights bound to it.
        if (state != State.COLLECTING || !hasTarget) { return; }
        flightTime += delta;
        for (Coin coin : coins) {
            if (coin.arrived) { continue; }
            if (flightTime - coin.delay < FLIGHT_SECONDS) { return; }
            coin.arrived = true;
            credit.arrived(1);
            if (state != State.COLLECTING) { return; }
        }
        cancel();
    }

    private boolean updateFall() {
        boolean landed = emitter.getActiveCount() == coins.length;
        for (int i = 0; i < coins.length; i++) {
            if (!emitter.getActiveArray()[i]) { continue; }
            Particle p = emitter.getParticles()[i];
            Coin coin = coins[i];
            if (!coin.positioned) {
                coin.positioned = true;
                coin.groundX = p.getX() + p.getWidth() * .5f;
                coin.groundY = p.getY() + p.getHeight() * .5f;
            }
            float age = api.particles().ageMillis(p) / 1000f;
            if (hands == null) {
                float t = Math.min(1f, age / FALL_SECONDS);
                coin.height = 150f * (1f - t * t);
            } else {
                Vector2 hand = hands[i % 2];
                float t = Math.min(1f, age / TOSS_SECONDS);
                coin.shiftX = (hand.x - coin.groundX) * (1 - t);
                // Constant horizontal velocity and a small upward impulse before gravity wins.
                coin.height = (hand.y - coin.groundY) * (1 - t * t) + 280f * t * (1 - t);
                coin.airborne = t < 1;
                if (coin.airborne) landed = false;
            }
            p.setCenter(coin.groundX + coin.shiftX, coin.groundY + coin.height);
        }
        return landed;
    }

    // Both producers read the same actor-space trajectory. Reproject from scratch every frame.
    void positionForLayer(float offsetX, float offsetY, float airX, float airY) {
        if (emitter == null) { return; }
        for (int i = 0; i < coins.length; i++) {
            if (emitter.getActiveArray()[i]) {
                Coin coin = coins[i];
                emitter.getParticles()[i].setCenter(coin.groundX + coin.shiftX + (coin.airborne ? airX : offsetX),
                    coin.groundY + coin.height + (coin.airborne ? airY : offsetY));
            }
        }
    }

    void drawWorld(WorldBatch batch, boolean air) {
        if (emitter == null) { return; }
        for (int i = 0; i < coins.length; i++) {
            if (emitter.getActiveArray()[i] && air == coins[i].airborne) {
                batch.draw(emitter.getParticles()[i]);
            }
        }
    }

    private void startCollection() {
        try {
            if (emitter.getActiveCount() != coins.length) {
                throw new IllegalStateException("Incomplete pile for " + kind.effect);
            }
            positionForLayer(0, 0, 0, 0);
            for (int i = 0; i < coins.length; i++) {
                Coin coin = coins[i];
                coin.image = api.particles().copyQuad(emitter.getParticles()[i], coin.worldQuad);
                coin.delay = i * STAGGER_SECONDS;
            }
            state = State.COLLECTING;
        } catch (RuntimeException | Error failure) {
            cancel();
            throw failure;
        }
        releaseEffect();
    }

    // Keep the drop site in world space. Only the scratch quad follows this frame's
    // camera, so coins waiting for their turn stay on the ground as the mage walks away.
    private void project(Coin coin, int layer, Viewport hud, int screenHeight) {
        coin.worldQuad.copyVertices(vertices, 0);
        for (int i = 0; i < Quad.FLOATS; i += Quad.VERTEX_SIZE) {
            api.render().worldToScreen(layer, vertices[i], vertices[i + 1], point);
            hud.unproject(point.set(point.x, screenHeight - point.y));
            vertices[i] = point.x;
            vertices[i + 1] = point.y;
        }
        float x = (vertices[0] + vertices[2 * Quad.VERTEX_SIZE]) * .5f;
        float y = (vertices[1] + vertices[2 * Quad.VERTEX_SIZE + 1]) * .5f;
        screen.setVertices(vertices, 0).setOrigin(x, y);
    }

    void drawHud(ScreenBatch batch, int actorLayer, Viewport hud, Vector2 target) {
        if (state != State.COLLECTING) { return; }
        for (Coin coin : coins) {
            if (coin.arrived) { continue; }
            project(coin, actorLayer, hud, batch.height());
            if (!coin.image.isCurrent()) {
                coin.image = api.assets().region(coin.image.assetId(), coin.image.frameIndex());
            }
            float startX = screen.getOriginX();
            float startY = screen.getOriginY();
            float t = MathUtils.clamp((flightTime - coin.delay) / FLIGHT_SECONDS, 0, 1);
            float u = t * t;
            float arc = Math.min(90f, .20f * Vector2.dst(startX, startY, target.x, target.y));
            float x = MathUtils.lerp(startX, target.x, u);
            float y = MathUtils.lerp(startY, target.y, u) + 4f * arc * u * (1f - u);
            float shrink = 1f - .8f * MathUtils.clamp((t - .65f) / .35f, 0, 1);
            screen.setOriginBasedPosition(x, y).setScale(shrink).setRotation(220f * u);
            screen.copyVertices(vertices, 0);
            for (int i = 0; i < Quad.FLOATS; i += Quad.VERTEX_SIZE) {
                hud.project(point.set(vertices[i], vertices[i + 1]));
                vertices[i] = point.x;
                vertices[i + 1] = point.y;
            }
            batch.setAlpha(1f - MathUtils.clamp((t - .85f) / .15f, 0, 1));
            batch.draw(coin.image, screen.setVertices(vertices, 0));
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
        credit = null;
        releaseEffect();
    }
}
