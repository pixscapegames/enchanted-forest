package games.pixscape.enchantedforest.forest.mage;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.LongArray;
import games.pixscape.runtime.api.AnimationRef;
import games.pixscape.runtime.api.AnimationsAPI;
import games.pixscape.runtime.api.AuthoredGeometryFacade;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.api.LayersAPI;
import games.pixscape.runtime.api.ParticleSource;
import games.pixscape.runtime.api.ParticlesAPI;
import games.pixscape.runtime.api.PixscapeAPI;
import games.pixscape.runtime.engine.PixscapeEngine;

/** Anchors and effect lifecycle; never selects the mage's animation. */
public final class MageEffects {
    private static final String STARS = "stars.p";
    private static final String WAVES = "ondes_elliptiques.p";
    static final String TRAIL = "mage_trail.p";
    private static final float TRAIL_HEIGHT = 30f, TRAIL_BEHIND = 14f;
    private static final float TRAIL_SIZE = 1.4f;
    private static final float POSITION_EPSILON = .002f;

    // Hand anchors in the right-facing artwork, measured from the bottom left.
    private static final float ART_WIDTH = 128, ART_HEIGHT = 170;
    private static final float[] STARS_X = {91, 91, 99, 107, 108, 94, 91, 91};
    private static final float[] STARS_Y = {97, 104, 108, 112, 117, 106, 98, 97};
    static final String SPELL_EFFECT = "sort_mage_electrique.p";
    // Center of the electric flash at the fingertips on mage_spell frame 4.
    static final int RELEASE_FRAME = 4;
    private static final float HAND_X = 107, HAND_Y = 108;
    private static final float VORTEX_SCALE = .55f;
    private static final float VORTEX_CENTER_X = 192, VORTEX_CENTER_Y = 250;
    private static final float GROUND_OFFSET_Y = -16;

    private final LayersAPI layers;
    private final AnimationsAPI animations;
    private final int vortexAsset;
    private final EntityRef mage;
    private final MagePose transform;
    private final AuthoredGeometryFacade dimensions;
    final SpellCalibration spell;
    private final LongArray spells = new LongArray(1);
    private final ParticleSource trails, projectiles, starsSource, wavesSource;
    int totalEmissions;
    private final int air, ground;
    private final Vector2 point = new Vector2();
    private AnimationRef vortex;
    private long trail, stars, waves;

    public interface SpellListener { void emitted(float x, float y, boolean left, float ageWithinUpdate); }
    private SpellListener spellListener;
    public void setSpellListener(SpellListener listener) { spellListener = listener; }
    public int spellLayer() { return air; }
    public int groundLayer() { return ground; }

    public SpellCalibration spell() { return spell; }

    public static void reserveTrails(PixscapeEngine engine) {
        engine.prepareParticlePool(TRAIL, 2);
    }

    MageEffects(PixscapeAPI api, EntityRef mage, MagePose transform) {
        animations = api.animations();
        layers = api.layers();
        this.mage = mage;
        this.transform = transform;
        dimensions = mage.geometry();
        if (!(dimensions.width() > 0 && dimensions.height() > 0))
            throw new IllegalStateException("Invalid mage dimensions");
        ground = layers.requireIndex("ground effects");
        air = layers.requireIndex("air");
        if (!(ground < transform.layer && transform.layer < air))
            throw new IllegalStateException("Required layer order: ground effects < mage < air");
        vortexAsset = animations.definition("vortex").assetId();
        ParticlesAPI particles = api.particles();
        projectiles = particles.createSource(SPELL_EFFECT).layer(air);
        starsSource = particles.createSource(STARS).layer(air).order(0).loop(true);
        wavesSource = particles.createSource(WAVES).layer(ground).order(0).loop(true);
        spell = SpellCalibration.prepare(particles);
        trails = particles.createSource(TRAIL).layer(ground).order(0)
                .ignoreAmbientLighting(true).size(TRAIL_SIZE).loop(true);
    }

    void followWalk(float dx, float dy, float walkDistance) {
        float distance2 = dx * dx + dy * dy;
        // Clamping can shorten a step. A larger jump is a reposition, not a walk.
        float limit = walkDistance + POSITION_EPSILON;
        if (distance2 <= POSITION_EPSILON * POSITION_EPSILON || distance2 > limit * limit) {
            finishTrail();
            return;
        }
        float back = TRAIL_BEHIND / (float) Math.sqrt(distance2);
        setGroundPoint(TRAIL_HEIGHT, dx * back, dy * back);
        if (trails.isActive(trail)) {
            trails.setPosition(trail, point.x, point.y);
        } else {
            trail = trails.play(point.x, point.y);
        }
    }

    void finishTrail() {
        if (trail == 0) return;
        // Let existing particles fade while the next walk can start its own trail.
        trails.complete(trail);
        trail = 0;
    }

    private void setHandPoint(boolean left, float artX, float artY) {
        float imageX = (left ? ART_WIDTH - artX : artX) * dimensions.width() / ART_WIDTH;
        float imageY = artY * dimensions.height() / ART_HEIGHT;
        transform.imageToWorld(imageX, imageY, point);
        layers.convertPoint(transform.layer, air, point);
    }

    // Sample the current simulation step before the hierarchy publishes its next pose.
    private void setGroundPoint(float height, float behindX, float behindY) {
        point.set(transform.groundX() - behindX, transform.groundY() + height - behindY);
        layers.convertPoint(transform.layer, ground, point);
    }

    void emit(boolean left, float ageWithinUpdate) {
        setHandPoint(left, HAND_X, HAND_Y);
        long token = projectiles.oneshot(point.x, point.y, left ? spell.left : spell.right);
        spells.add(token);
        totalEmissions++;
        if (spellListener != null) spellListener.emitted(point.x, point.y, left, ageWithinUpdate);
    }

    void removeFinishedSpells() {
        for (int i = spells.size - 1; i >= 0; i--) {
            if (!projectiles.isActive(spells.get(i))) {
                spells.removeIndex(i);
            }
        }
    }

    int activeSpellCount() { return spells.size; }
    int spellEntityId(int index) {
        return projectiles.entityId(spells.get(index));
    }

    void startIncantation() {
        stopIncantation();
        // Reserve both emissions now. Their first anchors are set before world processing.
        stars = starsSource.play(0, 0);
        try {
            waves = wavesSource.play(0, 0);
        } catch (RuntimeException | Error failure) {
            stopIncantation();
            throw failure;
        }
    }

    void updateIncantation(boolean left, float clipSeconds, float fps) {
        if (stars == 0) return;
        if (!mage.exists() || !starsSource.isActive(stars) || !wavesSource.isActive(waves)) {
            stopIncantation();
            return;
        }
        // Match AnimationSystem's frame duration at clip boundaries.
        int frame = (int) ((double) clipSeconds / (1f / fps)) % STARS_X.length;
        setHandPoint(left, STARS_X[frame], STARS_Y[frame]);
        starsSource.setPosition(stars, point.x, point.y);
        setGroundPoint(GROUND_OFFSET_Y, 0, 0);
        wavesSource.setPosition(waves, point.x, point.y);
    }

    int starsEntityId() { return starsSource.entityId(stars); }
    int wavesEntityId() { return wavesSource.entityId(waves); }

    void stopIncantation() {
        if (stars != 0) starsSource.remove(stars);
        if (waves != 0) wavesSource.remove(waves);
        stars = waves = 0;
    }

    void startVortex() {
        stopVortex();
        // Keeping a hidden sprite between spins changes how subsequent particles render.
        vortex = animations.spawn(vortexAsset, 0, 0);
        vortex.entity().renderOrder().set(ground, 0);
        vortex.transform().setOrigin(VORTEX_CENTER_X, VORTEX_CENTER_Y).setScale(VORTEX_SCALE);
        vortex.loop(true).play();
        vortex.animation().pause(); // Same action clock, each clip retains its own authored fps.
    }

    void updateVortex(float clipSeconds) {
        if (vortex == null) return;
        if (!mage.exists()) {
            stopVortex();
            return;
        }
        setGroundPoint(GROUND_OFFSET_Y, 0, 0);
        vortex.transform().setPosition(point.x, point.y);
        vortex.animation().setStateTime(clipSeconds);
    }

    boolean hasVortex() { return vortex != null && vortex.entity().exists(); }
    int vortexEntityId() { return vortex == null ? -1 : vortex.entityId(); }

    void stopVortex() {
        if (vortex == null) return;
        vortex.remove();
        vortex = null;
    }

    void dispose() {
        spellListener = null;
        trails.remove(trail);
        trail = 0;
        stopVortex();
        stopIncantation();
        for (int i = 0; i < spells.size; i++) {
            projectiles.remove(spells.get(i));
        }
        spells.clear();
    }
}
