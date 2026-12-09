package games.pixscape.enchantedforest;

import com.artemis.Aspect;
import com.artemis.utils.IntBag;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import games.pixscape.runtime.api.AnimationRef;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.api.ParticleRef;
import games.pixscape.runtime.api.TransformFacade;
import games.pixscape.runtime.component.*;
import games.pixscape.runtime.component.spatial.SpatialFootprintComponent;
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
    // Forward hand positions sampled from the eight authored incantation frames (Y-up).
    private static final float[] STARS_X = {290, 280, 310, 350, 350, 305, 290, 290};
    private static final float[] STARS_Y = {300, 320, 345, 350, 365, 335, 305, 300};
    static final String VORTEX = "vortex";
    static final String SPELL_EFFECT = "sort_mage_electrique.p";
    // Spell frame 4: forward palm/fingertips, pixels in the original 384x512 image, Y-up.
    static final int RELEASE_FRAME = 4;
    static final float HAND_X = 365, HAND_Y = 337;
    static final float VORTEX_SCALE = .55f;
    static final float VORTEX_CENTER_X = 192, VORTEX_CENTER_Y = 250;
    static final float GROUND_OFFSET_X = 0, GROUND_OFFSET_Y = -16;
    private final PixscapeEngine engine;
    private final EntityRef mage;
    private final TransformFacade transform;
    private final DimensionsComponent dimensions;
    private final SpatialFootprintComponent footprint;
    private final ParticleEffect spellDefinition = new ParticleEffect();
    private final Array<ParticleRef> spells = new Array<>();
    int totalEmissions;
    private final int mageLayer, air, ground, vortexAsset;
    private final Vector2 point = new Vector2();
    private AnimationRef vortex;
    private ParticleRef stars, waves;
    interface SpellListener { void emitted(float x, float y, boolean left, float ageWithinUpdate); }
    private SpellListener spellListener;
    void setSpellListener(SpellListener listener) { spellListener = listener; }
    int spellLayer() { return air; }
    int groundLayer() { return ground; }

    MageEffects(PixscapeEngine engine, EntityRef mage) {
        this.engine = engine;
        this.mage = mage;
        transform = mage.transform();
        dimensions = engine.getWorld().getMapper(DimensionsComponent.class).get(mage.entityId());
        footprint = engine.getWorld().getMapper(SpatialFootprintComponent.class).get(mage.entityId());
        if (footprint == null) throw new IllegalStateException("Mage needs its authored ground footprint");
        if (engine.getWorld().getMapper(GameObjectMemberComponent.class).has(mage.entityId()))
            throw new IllegalStateException("Mage action anchors expect the authored top-level actor");
        mageLayer = mage.renderOrder().layerIndex();
        ground = layer("ground effects");
        air = layer("air");
        if (!(ground < mageLayer && mageLayer < air))
            throw new IllegalStateException("Required layer order: ground effects < mage < air");
        vortexAsset = engine.api().animations().definition(VORTEX).assetId();
        RenderParticleSyncSystem particles = engine.getWorld().getSystem(RenderParticleSyncSystem.class);
        particles.requirePrepared(engine.getCurrentSceneAtlasTag(), SPELL_EFFECT);
        spellDefinition.loadEmitters(Gdx.files.internal(PixscapeEngine.RUNTIME_DIR_NAME + "/effects/" + SPELL_EFFECT));
        particles.requirePrepared(engine.getCurrentSceneAtlasTag(), STARS);
        particles.requirePrepared(engine.getCurrentSceneAtlasTag(), WAVES);
        // Replace the editor's placed reference effects with the action-owned hand effect.
        IntBag ids = engine.getWorld().getAspectSubscriptionManager()
            .get(Aspect.all(ParticleEmitterComponent.class, PixscapeIdentityComponent.class)).getEntities();
        for (int i = 0; i < ids.size(); i++) {
            int id = ids.get(i);
            ParticleEmitterComponent emitter = engine.getWorld().getMapper(ParticleEmitterComponent.class).get(id);
            PixscapeIdentityComponent identity = engine.getWorld().getMapper(PixscapeIdentityComponent.class).get(id);
            if (STARS.equals(emitter.effectPath) && "stars".equals(identity.name))
                engine.api().entities().requireEntityId(id).remove();
        }
    }

    private int layer(String name) {
        IntBag ids = engine.getWorld().getAspectSubscriptionManager()
            .get(Aspect.all(LayerComponent.class, LayerNameComponent.class)).getEntities();
        int result = -1;
        for (int i = 0; i < ids.size(); i++) {
            int id = ids.get(i);
            if (name.equals(engine.getWorld().getMapper(LayerNameComponent.class).get(id).name)) {
                if (result != -1) throw new IllegalStateException("Ambiguous layer: " + name);
                result = engine.getWorld().getMapper(LayerComponent.class).get(id).layerIndex;
            }
        }
        if (result < 0) throw new IllegalStateException("Missing layer: " + name);
        return result;
    }

    void emit(boolean left, float ageWithinUpdate) {
        float imageX = left ? dimensions.width - HAND_X : HAND_X;
        float x = (imageX - transform.originX()) * transform.scaleX();
        float y = (HAND_Y - transform.originY()) * transform.scaleY();
        float cos = MathUtils.cos(transform.rotationRad()), sin = MathUtils.sin(transform.rotationRad());
        point.set(transform.x() + x * cos - y * sin, transform.y() + x * sin + y * cos);
        convertLayer(point, air);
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
        updateIncantation(left, 0, 8);
    }
    void updateIncantation(boolean left, float elapsed, float fps) {
        if (stars == null) return;
        if (!mage.exists()) { stopIncantation(); return; }
        int frame = (int) (elapsed * fps) % STARS_X.length;
        float imageX = left ? dimensions.width - STARS_X[frame] : STARS_X[frame];
        float x = (imageX - transform.originX()) * transform.scaleX();
        float y = (STARS_Y[frame] - transform.originY()) * transform.scaleY();
        float cos = MathUtils.cos(transform.rotationRad()), sin = MathUtils.sin(transform.rotationRad());
        point.set(transform.x() + x * cos - y * sin, transform.y() + x * sin + y * cos);
        convertLayer(point, air);
        stars.transform().setPosition(point.x, point.y);
        point.set(transform.x() + footprint.localOffsetXPx * cos - footprint.localOffsetYPx * sin + GROUND_OFFSET_X,
            transform.y() + footprint.localOffsetXPx * sin + footprint.localOffsetYPx * cos + GROUND_OFFSET_Y);
        convertLayer(point, ground);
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
        float cos = MathUtils.cos(transform.rotationRad()), sin = MathUtils.sin(transform.rotationRad());
        point.set(transform.x() + footprint.localOffsetXPx * cos - footprint.localOffsetYPx * sin + GROUND_OFFSET_X,
            transform.y() + footprint.localOffsetXPx * sin + footprint.localOffsetYPx * cos + GROUND_OFFSET_Y);
        convertLayer(point, ground);
        vortex.transform().setPosition(point.x, point.y);
        vortex.animation().setStateTime(elapsed);
    }

    private void convertLayer(Vector2 point, int target) {
        // World positions before display parallax. Current authored layers all have factor 1.
        games.pixscape.runtime.render.LayerStateSOA layers = engine.getLayerState();
        point.x += (factor(layers.parallaxX, target) - factor(layers.parallaxX, mageLayer)) * engine.getCamera().position.x;
        point.y += (factor(layers.parallaxY, target) - factor(layers.parallaxY, mageLayer)) * engine.getCamera().position.y;
    }

    private static float factor(float[] values, int index) {
        return values == null || index >= values.length || Float.isNaN(values[index]) ? 1 : values[index];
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
        stopVortex();
        stopIncantation();
        for (ParticleRef spell : spells) spell.remove();
        spells.clear();
        spellDefinition.dispose();
    }
}
