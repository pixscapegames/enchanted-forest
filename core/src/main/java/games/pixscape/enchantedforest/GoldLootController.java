package games.pixscape.enchantedforest;

import com.badlogic.gdx.graphics.g2d.Batch;
import games.pixscape.runtime.particle.ParticleEffect;
import games.pixscape.runtime.particle.ParticleEmitter;
import com.badlogic.gdx.graphics.g2d.Sprite;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Array;

/** Application-side LibGDX controller; no Pixscape API changes or reflection.
 * One instance per pile. Sprite/emitter copies are application-owned; atlas textures remain scene-owned.
 * Call update once per game frame, submitWorld in the pre-render hook, drawHud in HUD.
 * Coordinates in both draw passes must use Y up; HUD camera must be orthographic.
 */
final class GoldLootController {
    public enum State { APPEARING, WAITING, COLLECTING, DONE }
    /** Map WORLD coordinates to HUD world coordinates, not raw screen pixels.
     * The same mapping must be used for every point. It must preserve angles
     * (usual unrotated orthographic world/HUD cameras with uniform zoom).
     */
    public interface WorldToHud { void map(float x, float y, Vector2 out); }
    public interface OnPoints { void arrived(int points); }
    private static final float SETTLE_SECONDS = .85f;
    private static final float STAGGER_SECONDS = .025f;
    private static final float FLIGHT_SECONDS = .65f;

    private static final float FALL_SECONDS = .50f;
    private static final class FallingCoin extends ParticleEmitter.Particle {
        boolean initialized;
        float groundX, groundY;
        FallingCoin(Sprite source) { super(source); }
        float ageSeconds() { return (life - currentLife) / 1000f; }
    }
    private static final class CoinEmitter extends ParticleEmitter {
        private final float fallHeight;
        CoinEmitter(ParticleEmitter source, float fallHeight) {
            super(source);
            this.fallHeight = fallHeight;
            // Position is controlled analytically here; no second physics integration.
            getVelocity().setActive(false);
            getWind().setActive(false);
            getGravity().setActive(false);
            setAttached(false);
        }
        @Override protected Particle newParticle(Sprite sprite) {
            return new FallingCoin(sprite);
        }
        @Override public void update(float delta) {
            super.update(delta);
            for (Particle p : getParticles()) if (p != null) {
                FallingCoin c = (FallingCoin)p;
                if (!c.initialized) {
                    c.groundX = c.getX() + c.getWidth() * .5f;
                    c.groundY = c.getY() + c.getHeight() * .5f;
                    c.initialized = true;
                }
                float t = MathUtils.clamp(c.ageSeconds() / FALL_SECONDS, 0, 1);
                c.setCenter(c.groundX, c.groundY + fallHeight * (1f - t * t));
            }
        }
        Particle[] particles() { return getParticles(); }
    }
    private static final class Flight {
        Sprite sprite;
        float startX, startY, width, height, rotation, delay;
        int points;
        boolean arrived;
    }
    private final CoinEmitter emitter;
    final float worldX, worldY, radiusX, radiusY;
    private float hudWidth, hudHeight;
    private final Array<Flight> flights = new Array<Flight>();
    private final Vector2 a = new Vector2(), b = new Vector2();
    private State state = State.APPEARING;
    private float appearTime, flightTime, targetX, targetY;
    private WorldToHud pendingMapper;
    private OnPoints callback;
    private int totalPoints;
    private boolean requested;

    /** Default height: 150 world units, i.e. 150 screen pixels at zoom/scale 1. */
    public GoldLootController(ParticleEffect loadedTemplate, float worldX, float worldY) {
        this(loadedTemplate, worldX, worldY, 150f);
    }
    /** For a fixed 150 screen pixels, supply the equivalent height in world units. */
    public GoldLootController(ParticleEffect loadedTemplate, float worldX, float worldY, float fallHeight) {
        if (fallHeight < 0 || Float.isNaN(fallHeight) || Float.isInfinite(fallHeight))
            throw new IllegalArgumentException("Invalid fall height");
        if (loadedTemplate == null || loadedTemplate.getEmitters().size != 1)
            throw new IllegalArgumentException("Expected pieces_or_chute150.p with one emitter");
        ParticleEmitter source = loadedTemplate.getEmitters().first();
        if (source.getSprites().size == 0)
            throw new IllegalArgumentException("Load the particle texture before creating the controller");
        if (source.getLife().getHighMin() < 2000)
            throw new IllegalArgumentException("Coin lifetime must exceed the settling window");
        this.worldX = worldX; this.worldY = worldY;
        radiusX = source.getSpawnWidth().getHighMax() * .5f;
        radiusY = source.getSpawnHeight().getHighMax() * .5f;
        emitter = new CoinEmitter(source, fallHeight);
        // Own Sprite values, but borrow the scene atlas textures until scene teardown.
        Array<Sprite> sprites = new Array<Sprite>();
        for (Sprite sprite : source.getSprites()) { sprites.add(new Sprite(sprite)); }
        emitter.setSprites(sprites);
        emitter.setContinuous(false);
        emitter.setPosition(worldX, worldY);
        emitter.start();
    }
    public State getState() { return state; }
    public boolean isComplete() { return state == State.DONE; }
    boolean isCollectionRequested() { return requested; }
    /** Refresh each frame if the label moves. Target is its center in HUD units. */
    public void setHudTarget(float x, float y) { targetX = x; targetY = y; }

    /** Request once. Early requests wait for the appearance to settle.
     * All visual coins together award exactly pointsToAward, once, at arrivals.
     * Returns false if already requested, finished or cancelled.
     */
    public boolean collect(WorldToHud mapper, float hudX, float hudY,
                           int pointsToAward, OnPoints onPoints) {
        if (requested || state == State.DONE) return false;
        if (mapper == null || pointsToAward < 0) throw new IllegalArgumentException();
        requested = true;
        pendingMapper = mapper;
        callback = onPoints;
        totalPoints = pointsToAward;
        setHudTarget(hudX, hudY);
        if (state == State.WAITING) startCollection();
        return true;
    }
    public void update(float delta) {
        if (delta < 0 || Float.isNaN(delta) || Float.isInfinite(delta))
            throw new IllegalArgumentException("Invalid delta");
        if (delta == 0) { return; }
        if (state == State.APPEARING) {
            float remaining = Math.min(delta, SETTLE_SECONDS - appearTime);
            // Bound emitter steps: avoid frame-rate-dependent bursts on a long frame.
            while (remaining > .000001f) {
                float step = Math.min(remaining, 1f / 120f);
                emitter.update(step);
                remaining -= step;
                appearTime += step;
            }
            if (appearTime >= SETTLE_SECONDS - .00001f) {
                state = State.WAITING;
                if (requested) startCollection();
            }
            // Collection starts here, with no artificial catch-up from before it.
            return;
        }
        // WAITING does not update the emitter: no drift, expiry or respawning.
        if (state != State.COLLECTING) return;
        flightTime += delta;
        int arrivals = 0;
        for (Flight f : flights) {
            if (f.arrived) { arrivals++; continue; }
            float t = MathUtils.clamp((flightTime - f.delay) / FLIGHT_SECONDS, 0, 1);
            float u = t * t; // slow takeoff then acceleration toward the label
            float arc = Math.min(90f, .20f * Vector2.dst(f.startX, f.startY, targetX, targetY));
            float x = MathUtils.lerp(f.startX, targetX, u);
            float y = MathUtils.lerp(f.startY, targetY, u) + 4f * arc * u * (1f - u);
            float shrink = 1f - .8f * MathUtils.clamp((t - .65f) / .35f, 0, 1);
            f.sprite.setScale(shrink);
            f.sprite.setCenter(x, y);
            f.sprite.setRotation(f.rotation + 220f * u);
            f.sprite.setAlpha(1f - MathUtils.clamp((t - .85f) / .15f, 0, 1));
            if (t >= 1f) {
                f.arrived = true; arrivals++;
                if (callback != null && f.points > 0) callback.arrived(f.points);
                if (state != State.COLLECTING) return; // callback may cancel
            }
        }
        if (arrivals == flights.size) {
            state = State.DONE;
            callback = null;
            flights.clear();
        }
    }
    private void startCollection() {
        ParticleEmitter.Particle[] particles = emitter.particles();
        // All non-null particles are active: never updated beyond .85 seconds,
        // source lifetime is 60 seconds, and this one-shot emitter never reuses slots.
        int count = 0;
        for (ParticleEmitter.Particle p : particles) if (p != null) count++;
        if (count == 0) throw new IllegalStateException("No emitted coins");
        int index = 0;
        for (ParticleEmitter.Particle p : particles) if (p != null) {
            float cx = p.getX() + p.getWidth() * .5f;
            float cy = p.getY() + p.getHeight() * .5f;
            pendingMapper.map(cx, cy, a);
            Flight f = new Flight(); f.startX = a.x; f.startY = a.y;
            pendingMapper.map(cx + p.getWidth() * p.getScaleX(), cy, b);
            f.width = a.dst(b);
            pendingMapper.map(cx, cy + p.getHeight() * p.getScaleY(), b);
            f.height = a.dst(b);
            f.rotation = p.getRotation(); f.delay = index * STAGGER_SECONDS;
            f.points = totalPoints / count + (index < totalPoints % count ? 1 : 0);
            f.sprite = new Sprite(p);
            f.sprite.setScale(1);
            f.sprite.setSize(f.width, f.height);
            f.sprite.setOriginCenter(); f.sprite.setCenter(f.startX, f.startY);
            flights.add(f); index++;
        }
        pendingMapper = null;
        flightTime = 0;
        state = State.COLLECTING;
    }
    /** Append to the Runtime world pass before sorting; never simulate here. */
    void submitWorld(GoldLootSystem renderer) {
        if (state == State.APPEARING || state == State.WAITING) {
            ParticleEmitter.Particle[] particles = emitter.getParticles();
            boolean[] active = emitter.getActiveArray();
            for (int i = 0; i < particles.length; i++) {
                if (active[i]) { renderer.submit(particles[i]); }
            }
        }
    }
    // Keep flight coordinates in a stable HUD-relative frame when its viewport resizes.
    void resizeHud(float width, float height) {
        if (hudWidth > 0 && hudHeight > 0 && (width != hudWidth || height != hudHeight)) {
            float sx = width / hudWidth, sy = height / hudHeight;
            for (Flight f : flights) {
                f.startX *= sx; f.startY *= sy;
                // Keep coin dimensions in HUD units: changing aspect ratio must not squash them.
            }
        }
        hudWidth = width; hudHeight = height;
    }
    /** batch already begun, with HUD projection and normal alpha blending. */
    public void drawHud(Batch batch) {
        if (state == State.COLLECTING)
            for (Flight f : flights) if (!f.arrived) f.sprite.draw(batch);
    }
    /** Scene teardown or cancellation; awards no remaining points. Textures shared. */
    public void cancel() {
        state = State.DONE; flights.clear(); pendingMapper = null; callback = null;
    }
}
