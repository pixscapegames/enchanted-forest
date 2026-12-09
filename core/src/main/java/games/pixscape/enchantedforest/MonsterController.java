package games.pixscape.enchantedforest;

import com.artemis.Aspect;
import com.artemis.World;
import com.artemis.utils.IntBag;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.utils.Array;
import games.pixscape.runtime.animation.AnimationDef;
import games.pixscape.runtime.api.*;
import games.pixscape.runtime.component.*;
import games.pixscape.runtime.component.spatial.SpatialFootprintComponent;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.gameobject.GameObjectAsset;
import games.pixscape.runtime.gameobject.GameObjectAssetLoader;
import games.pixscape.runtime.particle.ParticleEffect;
import games.pixscape.runtime.particle.ParticleEmitter;

/** Scene-owned monster and spell gameplay. No timers, delayed callbacks or global entity searches. */
final class MonsterController implements MageEffects.SpellListener, MonsterSpawn.SiteFilter {
    static final String ASSET = MonsterKind.MONSTER.asset, MEMBER = MonsterKind.MONSTER.member;
    static final float ROTATION_HIT_DELAY = .8f;
    private final PixscapeEngine engine;
    private final MonsterGroup group;
    final float size;
    final MonsterKind kind;
    private final int preferredSide;
    float spawnX, spawnY;
    private final World world;
    private final EntityRef mage;
    private final MageController mageController;
    private final MageEffects mageEffects;
    private final SpatialFootprintComponent mageFoot;
    private final GameObjectFactory factory;
    private final MonsterGeometry geometry;
    private final MonsterSpawn spawnSearch = new MonsterSpawn();
    private final ForestBounds groundLimits;
    private final AnimationDef[] clips = new AnimationDef[MonsterBrain.State.values().length];
    private final AnimationDef[] attacks;
    final MonsterBrain brain;
    private final int actorLayer, airLayer;
    private GameObjectInstance instance;
    private EntityRef visual;
    private MonsterTilt tilt;
    private QuadDeformFacade visualQuad;
    private final float[] bodyBox = new float[4];
    private int appliedRevision = -1;
    private final Array<Flight> shots = new Array<>();
    private long nextShotId;
    private float rotationHitCooldown;
    private float speed, life, emission, endSpeed, halfLength;
    private float targetX, targetY;
    private boolean spawnWarning, disposed;
    int spawnCount, acceptedHits, rotationHits;

    MonsterController(PixscapeEngine engine, MageController mageController, ForestBounds background) {
        this(engine, mageController, background, MonsterKind.MONSTER);
    }
    MonsterController(PixscapeEngine engine, MageController mageController, ForestBounds background, MonsterKind kind) {
        this(engine, mageController, background, null, 1, 0, kind);
    }
    MonsterController(PixscapeEngine engine, MageController mageController, ForestBounds background,
            MonsterGroup group, float size, int preferredSide, MonsterKind kind) {
        this.group = group; this.size = size; this.preferredSide = preferredSide;
        this.kind = kind; attacks = new AnimationDef[kind.attackCount];
        this.mageController = mageController;
        this.engine = engine; world = engine.getWorld();
        mage = engine.api().entities().requireName("mage");
        mageEffects = mageController.effects();
        mageFoot = world.getMapper(SpatialFootprintComponent.class).get(mage.entityId());
        actorLayer = mage.renderOrder().layerIndex(); airLayer = mageEffects.spellLayer();
        validateActorLayer();
        if (group == null) removePreviews(engine);
        factory = engine.api().gameObjects().prepare(kind.asset);
        GameObjectAsset asset = new GameObjectAssetLoader().load(Gdx.files.internal(PixscapeEngine.RUNTIME_DIR_NAME + "/" + kind.asset));
        geometry = new MonsterGeometry(asset, size, kind.member);
        resolve(MonsterBrain.State.APPEARING, kind.prefix + "_appears");
        resolve(MonsterBrain.State.CHASE, kind.prefix + "_walk");
        resolve(MonsterBrain.State.IDLE, kind.prefix + "_idle");
        resolve(MonsterBrain.State.ANGER, kind.prefix + "_anger");
        resolve(MonsterBrain.State.ATTACK, kind.prefix + "_attack");
        attacks[0] = clips[MonsterBrain.State.ATTACK.ordinal()];
        for (int i = 1; i < attacks.length; i++) attacks[i] = requireAnimation(kind.prefix + "_attack" + (i + 1));
        resolve(MonsterBrain.State.HURT, kind.prefix + "_hurt");
        if (kind.hasDeath) resolve(MonsterBrain.State.DEAD, kind.prefix + "_dead");
        resolve(MonsterBrain.State.DISAPPEARING, kind.prefix + "_disappears");
        float[] attackDurations = new float[attacks.length];
        for (int i = 0; i < attacks.length; i++) attackDurations[i] = duration(attacks[i]);
        brain = new MonsterBrain(duration(MonsterBrain.State.APPEARING), attackDurations,
            duration(MonsterBrain.State.HURT), kind.hasDeath ? duration(MonsterBrain.State.DEAD) : 0,
            duration(MonsterBrain.State.DISAPPEARING),
            duration(MonsterBrain.State.IDLE), duration(MonsterBrain.State.ANGER),
            geometry.reachRadius + mageFoot.radiusPx + MonsterBrain.ATTACK_GAP);
        // Full image remains inside the clearing at any visual inclination.
        float extent = geometry.travelExtent;
        groundLimits = new ForestBounds(background.minX + extent, background.minY + extent,
            background.maxX - extent, background.maxY - extent);
        calibrateSpell();
        if (group == null) mageEffects.setSpellListener(this);
        Gdx.app.log("Monster", "Ready: " + kind.prefix + "; spawn interval " + MonsterBrain.SPAWN_DELAY + "; actor layer " + actorLayer
            + "; speed=" + MonsterBrain.SPEED + "; attack range=" + brain.attackRange
            + "; spell dense-jet range=" + speed * life * (1 + endSpeed) * .5f);
    }

    private void validateActorLayer() {
        IntBag ids = world.getAspectSubscriptionManager().get(Aspect.all(LayerComponent.class)).getEntities();
        for (int i = 0; i < ids.size(); i++) {
            LayerComponent layer = world.getMapper(LayerComponent.class).get(ids.get(i));
            if (layer.layerIndex == actorLayer && layer.spatialEnabled) return;
        }
        throw new IllegalStateException("Mage layer must be the scene's Spatial actor layer");
    }
    static void removePreviews(PixscapeEngine engine) {
        World world = engine.getWorld();
        IntBag ids = world.getAspectSubscriptionManager().get(Aspect.all(GameObjectComponent.class)).getEntities();
        for (int i = 0; i < ids.size(); i++) {
            int id = ids.get(i);
            if (MonsterKind.owns(world.getMapper(GameObjectComponent.class).get(id).sourceAssetId))
                engine.api().entities().requireEntityId(id).remove();
        }
    }
    private void resolve(MonsterBrain.State state, String name) {
        clips[state.ordinal()] = requireAnimation(name);
    }
    private AnimationDef requireAnimation(String name) {
        AnimationDef def = engine.getAnimationRegistry().getByName(name);
        if (def == null || def.fps() <= 0 || def.clip(def.currentClip()) == null)
            throw new IllegalStateException("Missing monster animation: " + name);
        if (!geometry.visual.animation.animationAssetIds.contains(def.assetId()))
            throw new IllegalStateException(kind.member + " does not own " + name);
        return def;
    }
    private float duration(MonsterBrain.State state) {
        return duration(clips[state.ordinal()]);
    }
    private float duration(AnimationDef d) {
        return (Math.abs(d.clip(d.currentClip()).end() - d.clip(d.currentClip()).start()) + 1) / d.fps();
    }

    void update(float dt) {
        if (disposed) return;
        if (world != engine.getWorld() || !mage.exists()) { dispose(); return; }
        if (instance != null && !instance.exists()) { dispose(); return; }
        if (dt <= 0) return; // Freeze gameplay impacts as well as animations while paused/unfocused.
        rotationHitCooldown = Math.max(0, rotationHitCooldown - dt);
        readTarget();
        boolean wasTouchable = brain.touchable();
        float oldX = brain.x, oldY = brain.y;
        // Spatial footprints only control depth order. Decor does not block movement.
        float heldTime = Math.min(dt, mageController.incantationStep());
        if (heldTime > 0) brain.update(heldTime, targetX, targetY, groundLimits, true);
        if (dt > heldTime) brain.update(dt - heldTime, targetX, targetY, groundLimits);
        if (group == null && brain.spawnDue()) trySpawn();
        if (tilt != null) {
            boolean frozen = brain.state == MonsterBrain.State.HURT || brain.state == MonsterBrain.State.DEAD
                || brain.state == MonsterBrain.State.DISAPPEARING;
            boolean walking = brain.state == MonsterBrain.State.CHASE;
            if (tilt.update(walking ? brain.movedX : 0, walking ? brain.movedY : 0, dt, frozen)) {
                float[] q = tilt.offsets;
                visualQuad.set(q[0], q[1], q[2], q[3], q[4], q[5], q[6], q[7]);
            }
            geometry.bodyAtAngle(tilt.degrees, bodyBox);
        }
        for (int i = shots.size - 1; i >= 0; i--) {
            Flight shot = shots.get(i);
            shot.jet.advance(shot.first ? shot.initialAge : dt);
            shot.first = false;
            if (wasTouchable && brain.touchable()) {
                float px = parallaxDelta(actorLayer, airLayer, true);
                float py = parallaxDelta(actorLayer, airLayer, false);
                float[] b = bodyBox;
                if (shot.jet.hit(Math.min(oldX, brain.x) + b[0] + px, Math.min(oldY, brain.y) + b[1] + py,
                        Math.max(oldX, brain.x) + b[2] + px, Math.max(oldY, brain.y) + b[3] + py)
                        && brain.hit(brain.x - targetX, brain.y - targetY)) {
                    acceptedHits++;
                }
            }
            if (shot.jet.expired() || shot.jet.consumed) shots.removeIndex(i);
        }
        if (wasTouchable && brain.touchable() && mageController.rotationContactActive()
                && rotationHitCooldown <= 0) {
            float startX = targetX + mageController.rotationStartX - mage.transform().x();
            float startY = targetY + mageController.rotationStartY - mage.transform().y();
            if (RotationContact.touches(startX - oldX, startY - oldY, targetX - brain.x, targetY - brain.y,
                    geometry.reachRadius + mageFoot.radiusPx)) {
                float awayX = oldX - startX, awayY = oldY - startY;
                if (Math.abs(awayX) + Math.abs(awayY) < .001f) awayX = brain.left ? 1 : -1;
                if (brain.hit(awayX, awayY)) {
                    rotationHitCooldown = ROTATION_HIT_DELAY;
                    rotationHits++;
                }
            }
        }
        if (brain.attackImpact && brain.touchable())
            mageController.receiveHit(targetX - brain.x, targetY - brain.y);
        if (brain.state == MonsterBrain.State.DONE) {
            if (instance != null) {
                if (group != null) { group.disappeared(brain.x, brain.y); }
                instance.despawn();
            }
            instance = null; visual = null; tilt = null; visualQuad = null;
            return;
        }
        if (instance != null) {
            instance.root().transform().setPosition(brain.x - geometry.footX, brain.y - geometry.footY);
            applyAnimation();
        }
    }
    private void readTarget() {
        TransformFacade t = mage.transform();
        float c = (float) Math.cos(t.rotationRad()), s = (float) Math.sin(t.rotationRad());
        targetX = t.x() + mageFoot.localOffsetXPx * c - mageFoot.localOffsetYPx * s;
        targetY = t.y() + mageFoot.localOffsetXPx * s + mageFoot.localOffsetYPx * c;
    }
    private void trySpawn() {
        OrthographicCamera c = engine.getCamera();
        float width = c.viewportWidth * c.zoom, height = c.viewportHeight * c.zoom;
        float cx = c.position.x * factor(actorLayer, true), cy = c.position.y * factor(actorLayer, false);
        float[] b = geometry.image;
        float minX = Math.max(groundLimits.minX, cx - width / 2 - b[0] + MonsterSpawn.SCREEN_MARGIN);
        float minY = Math.max(groundLimits.minY, cy - height / 2 - b[1] + MonsterSpawn.SCREEN_MARGIN);
        float maxX = Math.min(groundLimits.maxX, cx + width / 2 - b[2] - MonsterSpawn.SCREEN_MARGIN);
        float maxY = Math.min(groundLimits.maxY, cy + height / 2 - b[3] - MonsterSpawn.SCREEN_MARGIN);
        float minimum = group == null
            ? Math.max(width * MonsterSpawn.MIN_WIDTH_FRACTION, brain.attackRange + geometry.radius)
            : Math.max(Math.min(width, height) * .18f, brain.attackRange + 40);
        if (minX < maxX && minY < maxY && spawnSearch.find(new ForestBounds(minX, minY, maxX, maxY),
                targetX, targetY, minimum, preferredSide, this)) {
            instance = factory.spawn(spawnSearch.x - geometry.footX, spawnSearch.y - geometry.footY, actorLayer);
            TransformFacade rootTransform = instance.root().transform();
            rootTransform.setScale(rootTransform.scaleX() * size, rootTransform.scaleY() * size);
            visual = instance.requireMember(kind.member);
            visualQuad = visual.quadDeform();
            tilt = new MonsterTilt(geometry.visual.dimensions.width, geometry.visual.dimensions.height,
                geometry.visualPivotX, geometry.visualPivotY,
                geometry.scaleX, geometry.scaleY, new float[]{visualQuad.bottomLeftX(), visualQuad.bottomLeftY(),
                    visualQuad.bottomRightX(), visualQuad.bottomRightY(), visualQuad.topRightX(), visualQuad.topRightY(),
                    visualQuad.topLeftX(), visualQuad.topLeftY()});
            EntityRef owner = visual.spatial().resolvedOwner();
            if (owner == null) {
                visual.spatial().addFootprint().setFootprint(geometry.footprintX, geometry.footprintY, geometry.radius);
            } else if (size != 1) {
                SpatialEntityFacade footprint = owner.spatial();
                footprint.setFootprint(footprint.footprintOffsetX() * size,
                    footprint.footprintOffsetY() * size, footprint.footprintRadius() * size);
            }
            spawnX = spawnSearch.x; spawnY = spawnSearch.y;
            brain.spawn(spawnSearch.x, spawnSearch.y, targetX);
            spawnCount++;
            applyAnimation();
        } else {
            brain.deferSpawn();
            if (!spawnWarning) {
                spawnWarning = true;
                Gdx.app.log("Monster", "Spawn deferred: no fully visible position at the required distance; retrying once/second.");
            }
        }
    }
    boolean spawnNow() {
        if (disposed || brain.state != MonsterBrain.State.WAITING) return false;
        readTarget(); trySpawn();
        return instance != null;
    }
    @Override public boolean accepts(float x, float y) { return group == null || group.canSpawn(this, x, y); }
    float groundRadius() { return geometry.reachRadius; }
    private void applyAnimation() {
        AnimationDef d = brain.state == MonsterBrain.State.ATTACK
            ? attacks[brain.attackVariant] : clips[brain.state.ordinal()];
        boolean looping = brain.state == MonsterBrain.State.CHASE || brain.state == MonsterBrain.State.IDLE;
        if (appliedRevision != brain.revision) {
            visual.animation().play(d.assetId(), d.currentClip()).setLoop(looping).pause();
            appliedRevision = brain.revision;
        }
        float time = looping ? brain.elapsed : Math.min(brain.elapsed, duration(d) - .0001f);
        visual.animation().setStateTime(time);
        // User-confirmed convention: the source images face LEFT, so flip when travelling RIGHT.
        visual.sprite().setFlip(!brain.left, false);
    }

    private void calibrateSpell() {
        ParticleEffect effect = new ParticleEffect();
        effect.loadEmitters(Gdx.files.internal(PixscapeEngine.RUNTIME_DIR_NAME + "/effects/" + MageEffects.SPELL_EFFECT));
        ParticleEmitter e = effect.findEmitter("Eclairs_cyan");
        if (e == null || e.getVelocity().getScaling().length != 2 || e.getVelocity().getTimeline()[0] != 0
                || e.getVelocity().getTimeline()[1] != 1)
            throw new IllegalStateException("Recalibrate spell collision for the changed cyan emitter curve");
        speed = (e.getVelocity().getHighMin() + e.getVelocity().getHighMax()) * .5f;
        endSpeed = e.getVelocity().getScaling()[1];
        life = (e.getLife().getHighMin() + e.getLife().getHighMax()) * .0005f;
        emission = (e.getDuration().getLowMin() + e.getDuration().getLowMax()) * .0005f;
        halfLength = (e.getXScale().getHighMin() + e.getXScale().getHighMax()) * .25f;
        effect.dispose(); // loadEmitters never loads/owns textures.
    }
    @Override public void emitted(float x, float y, boolean left, float ageWithinUpdate) {
        if (disposed) return;
        shots.add(new Flight(new SpellJet(++nextShotId, x, y, left, speed, life, emission, endSpeed,
            halfLength), ageWithinUpdate));
    }
    private float factor(int layer, boolean horizontal) {
        float[] values = horizontal ? engine.getLayerState().parallaxX : engine.getLayerState().parallaxY;
        return values == null || layer >= values.length || Float.isNaN(values[layer]) ? 1 : values[layer];
    }
    private float parallaxDelta(int source, int destination, boolean horizontal) {
        return (factor(destination, horizontal) - factor(source, horizontal))
            * (horizontal ? engine.getCamera().position.x : engine.getCamera().position.y);
    }
    EntityRef visual() { return visual; }
    GameObjectInstance instance() { return instance; }
    int activeShots() { return shots.size; }
    float tiltDegrees() { return tilt == null ? 0 : tilt.degrees; }
    void dispose() {
        if (disposed) return;
        disposed = true; brain.cancel();
        if (group == null) mageEffects.setSpellListener(null);
        shots.clear();
        if (instance != null) instance.despawn();
        instance = null; visual = null; tilt = null; visualQuad = null;
    }
    private static final class Flight {
        final SpellJet jet;
        final float initialAge;
        boolean first = true;
        Flight(SpellJet jet, float initialAge) { this.jet = jet; this.initialAge = initialAge; }
    }
}
