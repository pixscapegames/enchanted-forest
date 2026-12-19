package games.pixscape.enchantedforest;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import games.pixscape.runtime.api.AnimationRef;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.api.ParticleRef;
import games.pixscape.runtime.api.TransformFacade;
import games.pixscape.runtime.component.DimensionsComponent;
import games.pixscape.runtime.component.ParticleOverridesComponent;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.system.RenderParticleSyncSystem;
import games.pixscape.runtime.particle.ParticleEffect;
import games.pixscape.runtime.particle.ParticleEmitter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.utils.Array;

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
    private final DimensionsComponent dimensions;
    private final ParticleEffect spellDefinition = new ParticleEffect();
    private final Array<ParticleRef> spells = new Array<>();
    int totalEmissions;
    private final int mageLayer, air, ground, vortexAsset;
    private final Vector2 point = new Vector2();
    private AnimationRef vortex;
    private ParticleRef stars, waves, trail;
    private TransformFacade trailTransform;
    interface SpellListener { void emitted(float x, float y, boolean left, float ageWithinUpdate); }
    private SpellListener spellListener;
    void setSpellListener(SpellListener listener) { spellListener = listener; }
    int spellLayer() { return air; }
    int groundLayer() { return ground; }

    MageEffects(PixscapeEngine engine, EntityRef mage, MagePose transform) {
        this.engine = engine;
        this.mage = mage;
        this.transform = transform;
        dimensions = engine.getWorld().getMapper(DimensionsComponent.class).get(mage.entityId());
        mageLayer = mage.renderOrder().layerIndex();
        ground = engine.api().layers().requireIndex("ground effects");
        air = engine.api().layers().requireIndex("air");
        if (!(ground < mageLayer && mageLayer < air))
            throw new IllegalStateException("Required layer order: ground effects < mage < air");
        vortexAsset = engine.api().animations().definition(VORTEX).assetId();
        RenderParticleSyncSystem particles = engine.getWorld().getSystem(RenderParticleSyncSystem.class);
        particles.requirePrepared(engine.getCurrentSceneAtlasTag(), SPELL_EFFECT);
        spellDefinition.loadEmitters(Gdx.files.internal(PixscapeEngine.RUNTIME_DIR_NAME + "/effects/" + SPELL_EFFECT));
        particles.requirePrepared(engine.getCurrentSceneAtlasTag(), STARS);
        particles.requirePrepared(engine.getCurrentSceneAtlasTag(), WAVES);
        particles.requirePrepared(engine.getCurrentSceneAtlasTag(), TRAIL);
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
        if (trail != null && trail.entity().exists()) {
            trailTransform.setPosition(point.x, point.y);
            return;
        }
        trail = engine.api().particles().spawn(TRAIL, point.x, point.y);
        // Bind the lazy facade while creating the source, before its first moving frame.
        trailTransform = trail.transform();
        trail.entity().renderOrder().set(ground, 0);
        trail.particles().setIgnoreAmbientLighting(true);
        // Keep the small sparks legible at the gameplay zoom without changing the pooled emitters.
        engine.api().ecs().mapper(ParticleOverridesComponent.class).create(trail.entityId()).sizeMul = TRAIL_SIZE;
        trail.loop(true).play();
    }

    void finishTrail() {
        if (trail == null) return;
        if (trail.entity().exists()) trail.complete();
        trail = null;
        trailTransform = null;
    }

    private void setHandPoint(boolean left, float artX, float artY) {
        float imageX = (left ? ART_WIDTH - artX : artX) * dimensions.width / ART_WIDTH;
        float imageY = artY * dimensions.height / ART_HEIGHT;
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
        ParticleRef spell = engine.api().particles().oneshot(SPELL_EFFECT, point.x, point.y);
        spell.entity().renderOrder().set(air, 0);
        orientSpell(spell.particles().prepareEffect(), left);
        spells.add(spell);
        totalEmissions++;
        if (spellListener != null) spellListener.emitted(point.x, point.y, left, ageWithinUpdate);
    }

    private void orientSpell(ParticleEffect effect, boolean left) {
        // Restore authored values on EVERY acquisition: a pooled instance may have fired left.
        for (int i = 0; i < spellDefinition.getEmitters().size; i++) {
            ParticleEmitter.ScaledNumericValue source = spellDefinition.getEmitters().get(i).getAngle();
            ParticleEmitter.ScaledNumericValue angle = effect.getEmitters().get(i).getAngle();
            angle.set(source);
            if (left) {
                angle.setLow(180 - source.getLowMax(), 180 - source.getLowMin());
                float base = source.isRelative() ? 0 : 180;
                angle.setHigh(base - source.getHighMax(), base - source.getHighMin());
            }
        }
    }

    void startIncantation(boolean left) {
        stopIncantation();
        stars = engine.api().particles().spawn(STARS, 0, 0);
        stars.entity().renderOrder().set(air, 0);
        stars.loop(true).play();
        waves = engine.api().particles().spawn(WAVES, 0, 0);
        waves.entity().renderOrder().set(ground, 0);
        waves.loop(true).play();
        positionIncantation(left, 0);
    }
    void updateIncantation(boolean left, float elapsed, float fps) {
        if (stars == null) return;
        if (!mage.exists()) { stopIncantation(); return; }
        // Match AnimationSystem's frame duration at clip boundaries.
        int frame = (int) ((double) elapsed / (1f / fps)) % STARS_X.length;
        positionIncantation(left, frame);
    }

    private void positionIncantation(boolean left, int frame) {
        setHandPoint(left, STARS_X[frame], STARS_Y[frame]);
        stars.transform().setPosition(point.x, point.y);
        setGroundPoint();
        waves.transform().setPosition(point.x, point.y);
    }
    ParticleRef stars() { return stars; }
    ParticleRef waves() { return waves; }
    void stopIncantation() {
        if (stars != null) stars.remove();
        stars = null;
        if (waves != null) waves.remove();
        waves = null;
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
            if (!spells.get(i).entity().exists()) spells.removeIndex(i);
        }
    }
    int activeSpellCount() { return spells.size; }
    ParticleRef spell(int index) { return spells.get(index); }
    int vortexEntityId() { return vortex == null ? -1 : vortex.entityId(); }
    void stopVortex() {
        if (vortex != null) vortex.remove();
        vortex = null;
    }
    void dispose() {
        spellListener = null;
        if (trail != null && trail.entity().exists()) trail.remove();
        trail = null;
        trailTransform = null;
        stopVortex();
        stopIncantation();
        for (ParticleRef spell : spells) spell.remove();
        spells.clear();
        spellDefinition.dispose();
    }
}
