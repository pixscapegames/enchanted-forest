package games.pixscape.enchantedforest;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.LongArray;
import games.pixscape.runtime.api.AnimationRef;
import games.pixscape.runtime.api.AuthoredGeometryFacade;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.api.ParticleSource;
import games.pixscape.runtime.api.ParticlesAPI;
import games.pixscape.runtime.engine.PixscapeEngine;

/** Anchors and effect lifecycle; never selects the mage's animation. */
final class MageEffects {
    static final String STARS = "stars.p";
    static final String WAVES = "ondes_elliptiques.p";
    static final String TRAIL = "mage_trail.p";
    private static final float TRAIL_HEIGHT = 30f, TRAIL_BEHIND = 14f;
    private static final float TRAIL_SIZE = 1.4f;
    private static final float POSITION_EPSILON = .002f;
    // Hand anchors in the right-facing artwork, measured from the bottom left.
    private static final float ART_WIDTH = 128, ART_HEIGHT = 170;
    private static final float[] STARS_X = {91, 91, 99, 107, 108, 94, 91, 91};
    private static final float[] STARS_Y = {97, 104, 108, 112, 117, 106, 98, 97};
    static final String VORTEX = "vortex";
    static final String SPELL_EFFECT = "sort_mage_electrique.p";
    // Center of the electric flash at the fingertips on mage_spell frame 4.
    static final int RELEASE_FRAME = 4;
    private static final float HAND_X = 107, HAND_Y = 108;
    static final float VORTEX_SCALE = .55f;
    static final float VORTEX_CENTER_X = 192, VORTEX_CENTER_Y = 250;
    static final float GROUND_OFFSET_X = 0, GROUND_OFFSET_Y = -16;
    private final PixscapeEngine engine;
    private final EntityRef mage;
    private final MagePose transform;
    private final AuthoredGeometryFacade dimensions;
    final SpellCalibration spell;
    private final LongArray spells = new LongArray(1);
    private final ParticleSource trails, projectiles, starsSource, wavesSource;
    int totalEmissions;
    private final int mageLayer, air, ground, vortexAsset;
    private final Vector2 point = new Vector2();
    private AnimationRef vortex;
    private long trail, stars, waves;
    interface SpellListener { void emitted(float x, float y, boolean left, float ageWithinUpdate); }
    private SpellListener spellListener;
    void setSpellListener(SpellListener listener) { spellListener = listener; }
    int spellLayer() { return air; }
    int groundLayer() { return ground; }

    MageEffects(PixscapeEngine engine, EntityRef mage, MagePose transform) {
        this.engine = engine;
        this.mage = mage;
        this.transform = transform;
        dimensions = mage.geometry();
        if (!(dimensions.width() > 0 && dimensions.height() > 0))
            throw new IllegalStateException("Invalid mage dimensions");
        mageLayer = mage.renderOrder().layerIndex();
        ground = engine.api().layers().requireIndex("ground effects");
        air = engine.api().layers().requireIndex("air");
        if (!(ground < mageLayer && mageLayer < air))
            throw new IllegalStateException("Required layer order: ground effects < mage < air");
        vortexAsset = engine.api().animations().definition(VORTEX).assetId();
        ParticlesAPI particles = engine.api().particles();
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
        point.set(transform.groundX() - dx * back, transform.groundY() + TRAIL_HEIGHT - dy * back);
        engine.api().layers().convertPoint(mageLayer, ground, point);
        if (trails.isActive(trail)) {
            trails.setPosition(trail, point.x, point.y);
        } else {
            trail = trails.play(point.x, point.y);
        }
    }

    void finishTrail() {
        trails.complete(trail);
        trail = 0;
    }

    private void setHandPoint(boolean left, float artX, float artY) {
        float imageX = (left ? ART_WIDTH - artX : artX) * dimensions.width() / ART_WIDTH;
        float imageY = artY * dimensions.height() / ART_HEIGHT;
        float x = (imageX - transform.originX()) * transform.scaleX();
        float y = (imageY - transform.originY()) * transform.scaleY();
        float cos = MathUtils.cos(transform.rotationRad()), sin = MathUtils.sin(transform.rotationRad());
        point.set(transform.x() + x * cos - y * sin, transform.y() + x * sin + y * cos);
        engine.api().layers().convertPoint(mageLayer, air, point);
    }

    private void setGroundPoint() {
        point.set(transform.groundX() + GROUND_OFFSET_X, transform.groundY() + GROUND_OFFSET_Y);
        engine.api().layers().convertPoint(mageLayer, ground, point);
    }

    void emit(boolean left, float ageWithinUpdate) {
        setHandPoint(left, HAND_X, HAND_Y);
        long token = projectiles.oneshot(point.x, point.y, left ? spell.left : spell.right);
        spells.add(token);
        totalEmissions++;
        if (spellListener != null) spellListener.emitted(point.x, point.y, left, ageWithinUpdate);
    }

    void startIncantation(boolean left) {
        stopIncantation();
        stars = starsSource.play(0, 0);
        try {
            waves = wavesSource.play(0, 0);
            positionIncantation(left, 0);
        } catch (RuntimeException | Error failure) {
            stopIncantation();
            throw failure;
        }
    }

    void updateIncantation(boolean left, float elapsed, float fps) {
        if (stars == 0) return;
        if (!mage.exists() || !starsSource.isActive(stars) || !wavesSource.isActive(waves)) {
            stopIncantation();
            return;
        }
        // Match AnimationSystem's frame duration at clip boundaries.
        int frame = (int) ((double) elapsed / (1f / fps)) % STARS_X.length;
        positionIncantation(left, frame);
    }

    private void positionIncantation(boolean left, int frame) {
        setHandPoint(left, STARS_X[frame], STARS_Y[frame]);
        starsSource.setPosition(stars, point.x, point.y);
        setGroundPoint();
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
        vortex = engine.api().animations().spawn(vortexAsset, 0, 0);
        vortex.entity().renderOrder().set(ground, 0);
        vortex.transform().setOrigin(VORTEX_CENTER_X, VORTEX_CENTER_Y).setScale(VORTEX_SCALE);
        vortex.loop(true).play();
        vortex.animation().pause(); // Same action clock, each clip retains its own authored fps.
        updateVortex(0);
    }

    void updateVortex(float elapsed) {
        if (vortex == null) return;
        if (!mage.exists()) { stopVortex(); return; }
        setGroundPoint();
        vortex.transform().setPosition(point.x, point.y);
        vortex.animation().setStateTime(elapsed);
    }

    boolean hasVortex() { return vortex != null && vortex.entity().exists(); }
    void update() {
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
    int vortexEntityId() { return vortex == null ? -1 : vortex.entityId(); }
    void stopVortex() {
        if (vortex != null) vortex.remove();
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
