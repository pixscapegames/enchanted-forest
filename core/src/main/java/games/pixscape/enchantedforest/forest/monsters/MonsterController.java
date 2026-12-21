package games.pixscape.enchantedforest.forest.monsters;

import com.artemis.Aspect;
import com.artemis.World;
import com.artemis.utils.IntBag;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Pool;
import games.pixscape.enchantedforest.forest.animation.AnimationSpeed;
import games.pixscape.enchantedforest.forest.mage.MageController;
import games.pixscape.enchantedforest.forest.mage.MageEffects;
import games.pixscape.enchantedforest.forest.mage.MagePose;
import games.pixscape.enchantedforest.forest.mage.SpellCalibration;
import games.pixscape.enchantedforest.forest.terrain.ForestBounds;
import games.pixscape.enchantedforest.forest.terrain.RotationContact;
import games.pixscape.runtime.api.*;
import games.pixscape.runtime.component.GameObjectComponent;
import games.pixscape.runtime.engine.PixscapeEngine;

/** One scheduled actor, its live hierarchy and the spell contacts it receives. */
final class MonsterController implements MageEffects.SpellListener, MonsterSpawn.SiteFilter {
    static final float ROTATION_HIT_DELAY = .8f;
    // Frame 11 of the 340x170 source: the glowing tip is near (270, 106) from top left.
    // Include the bright core of the flash, excluding the long fading rays.
    private static final float STAFF_REACH = 112f, STAFF_TIP_Y = -21f, STAFF_HALF_HEIGHT = 14f;
    private final PixscapeEngine engine;
    private final MonsterGroup group;
    final float size;
    final MonsterKind kind;
    private final int slot, preferredSide;
    float spawnX, spawnY;
    private final EntityRef mage;
    private final MageController mageController;
    private final MageEffects mageEffects;
    private final MagePose magePose;
    private PreparedMonster prepared;
    private final MonsterGeometry geometry;
    private final MonsterSpawn spawnSearch = new MonsterSpawn();
    private final ForestBounds groundLimits;
    final MonsterBrain brain;
    private final int actorLayer, airLayer;
    private final Vector2 hitOffset = new Vector2();
    private final Vector2 cameraCenter = new Vector2();
    private GameObjectInstance instance;
    private EntityRef visual;
    private MonsterTilt tilt;
    private QuadDeformFacade visualQuad;
    private final float[] bodyBox = new float[4];
    private boolean bodyReady;
    private int appliedRevision = -1;
    private final Array<Flight> shots = new Array<>(1);
    private final Pool<Flight> flights = new Pool<Flight>(1) {
        @Override
        protected Flight newObject() {
            return new Flight();
        }
    };
    private long nextShotId;
    private float rotationHitCooldown;
    private float targetX, targetY;
    private boolean spawnWarning, disposed;
    int spawnCount, acceptedHits, rotationHits;

    MonsterController(PixscapeEngine engine, MageController mageController, ForestBounds background) {
        this(engine, mageController, background, null, 0, 1, 0, prepareSolo(engine));
    }

    private static PreparedMonster prepareSolo(PixscapeEngine engine) {
        removePreviews(engine);
        return new PreparedMonster(engine, MonsterKind.MONSTER);
    }

    MonsterController(PixscapeEngine engine, MageController mageController, ForestBounds background,
            MonsterGroup group, int slot, float size, int preferredSide, PreparedMonster prepared) {
        // Each listener sweeps its own jet, even when one cast reaches the entire group.
        flights.fill(1);
        this.group = group;
        this.slot = slot;
        this.size = size;
        this.preferredSide = preferredSide;
        this.prepared = prepared;
        kind = prepared.kind;
        this.mageController = mageController;
        this.engine = engine;
        mage = mageController.actor();
        mageEffects = mageController.effects();
        magePose = mageController.transform();
        actorLayer = magePose.layer();
        airLayer = mageEffects.spellLayer();
        if (!engine.api().layers().isSpatial(actorLayer)) {
            throw new IllegalStateException("Mage layer must be the scene's Spatial actor layer");
        }
        MemberPlacement placement = new MemberPlacement();
        prepared.member.copyPlacement(size, placement);
        geometry = new MonsterGeometry(placement, size);
        brain = prepared.newBrain(geometry.reachRadius + magePose.footRadius() + MonsterBrain.ATTACK_GAP);
        // Full image remains inside the clearing at any visual inclination.
        float extent = geometry.travelExtent;
        groundLimits = background.inset(extent, extent);
        SpellCalibration spell = mageEffects.spell();
        if (group == null) mageEffects.setSpellListener(this);
        Gdx.app.log("Monster", "Ready: " + kind.prefix + "; spawn interval " + MonsterBrain.SPAWN_DELAY + "; actor layer " + actorLayer
            + "; speed=" + MonsterBrain.SPEED * AnimationSpeed.monsters() + "; attack range=" + brain.attackRange
            + "; spell dense-jet range=" + spell.speed() * spell.life() * (1 + spell.endSpeed()) * .5f);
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

    void update(float worldSeconds) {
        if (retireIfInvalid() || worldSeconds <= 0) return;

        rotationHitCooldown = Math.max(0, rotationHitCooldown - worldSeconds);
        readTarget();
        float oldX = brain.x, oldY = brain.y;
        boolean wasTouchable = brain.touchable();

        float rate = brain.state == MonsterBrain.State.WAITING ? 1f : AnimationSpeed.monsters();
        advanceBrain(worldSeconds, rate);
        if (group == null && brain.spawnDue()) trySpawn();
        updateTilt(worldSeconds * rate);

        // Resolve incoming hits first. A wound cancels this actor's pending swing.
        advanceShots(worldSeconds, oldX, oldY, wasTouchable);
        if (wasTouchable && brain.touchable()) checkStaff();
        if (wasTouchable && brain.touchable()) checkRotation(oldX, oldY);
        if (brain.attackImpact && brain.touchable()) {
            float dx = targetX - brain.x, dy = targetY - brain.y;
            if (group == null) mageController.receiveHit(dx, dy);
            else group.considerStrike(slot, dx, dy);
        }

        if (brain.state == MonsterBrain.State.DONE) finishDisappearance();
        else if (instance != null) syncPoseAndAnimation();
    }

    private boolean retireIfInvalid() {
        if (disposed) return true;
        // A surviving root does not guarantee that its animated member still exists.
        boolean lostActor = instance != null && (!instance.exists() || !visual.exists());
        if (mage.exists() && !lostActor) return false;
        dispose();
        return true;
    }

    private void advanceBrain(float worldSeconds, float rate) {
        // Incantation can end partway through this step. Advance the held portion first.
        float held = Math.min(worldSeconds, mageController.incantationStep());
        if (held > 0) brain.update(held * rate, targetX, targetY, groundLimits, true);
        if (worldSeconds > held) brain.update((worldSeconds - held) * rate, targetX, targetY, groundLimits);
    }

    private void updateTilt(float clipSeconds) {
        if (tilt == null) return;
        // Only accepted walking motion contributes to the visual angle.
        if (tilt.update(brain.movedX, brain.movedY, clipSeconds, brain.state.freezesTilt())) {
            bodyReady = false;
            float[] q = tilt.offsets;
            visualQuad.set(q[0], q[1], q[2], q[3], q[4], q[5], q[6], q[7]);
        }
    }

    private float[] bodyAtCurrentTilt() {
        if (!bodyReady) {
            geometry.bodyAtAngle(tilt.degrees, bodyBox);
            bodyReady = true;
        }
        return bodyBox;
    }

    private void advanceShots(float worldSeconds, float oldX, float oldY, boolean wasTouchable) {
        if (shots.size == 0) return;
        if (wasTouchable && brain.touchable()) {
            engine.api().layers().offsetBetween(actorLayer, airLayer, hitOffset);
        }
        // Newest jet first. Even an invulnerable target must age and return its jets.
        for (int i = shots.size - 1; i >= 0; i--) {
            Flight shot = shots.get(i);
            shot.jet.advance(shot.first ? shot.initialAge : worldSeconds);
            shot.first = false;
            if (wasTouchable && brain.touchable() && jetTouchesBody(shot.jet, oldX, oldY)
                    && brain.hit(brain.x - targetX, brain.y - targetY)) {
                acceptedHits++;
            }
            if (shot.jet.expired() || shot.jet.consumed) flights.free(shots.removeIndex(i));
        }
    }

    private boolean jetTouchesBody(SpellJet jet, float oldX, float oldY) {
        // Sweep both ground positions with the final inclination of this step.
        float[] b = bodyAtCurrentTilt();
        return jet.hit(Math.min(oldX, brain.x) + b[0] + hitOffset.x,
            Math.min(oldY, brain.y) + b[1] + hitOffset.y,
            Math.max(oldX, brain.x) + b[2] + hitOffset.x,
            Math.max(oldY, brain.y) + b[3] + hitOffset.y);
    }

    private void checkStaff() {
        int direction = mageController.staffImpactDirection();
        if (direction == 0) return;
        float dx = brain.x - targetX, dy = brain.y - targetY;
        // Check the ground lane independently of the tall sprite's torso.
        float forward = dx * direction;
        if (forward < 0 || forward > STAFF_REACH * Math.abs(magePose.scaleX()) + geometry.reachRadius) return;
        if (Math.abs(dy) > magePose.footRadius() + geometry.reachRadius * .35f) return;
        float tipY = magePose.y() + STAFF_TIP_Y * magePose.scaleY();
        float halfHeight = STAFF_HALF_HEIGHT * Math.abs(magePose.scaleY());
        float[] body = bodyAtCurrentTilt();
        if (brain.y + body[1] > tipY + halfHeight || brain.y + body[3] < tipY - halfHeight) return;
        if (Math.abs(dx) + Math.abs(dy) < .001f) dx = direction;
        brain.hit(dx, dy, MonsterBrain.STAFF_RECOIL);
    }

    private void checkRotation(float oldX, float oldY) {
        if (!mageController.rotationContactActive() || rotationHitCooldown > 0) return;
        float startX = targetX + mageController.rotationStartX() - magePose.x();
        float startY = targetY + mageController.rotationStartY() - magePose.y();
        if (!RotationContact.touches(startX - oldX, startY - oldY, targetX - brain.x, targetY - brain.y,
                geometry.reachRadius + magePose.footRadius())) return;

        float awayX = oldX - startX, awayY = oldY - startY;
        if (Math.abs(awayX) + Math.abs(awayY) < .001f) awayX = brain.left ? 1 : -1;
        if (brain.hit(awayX, awayY)) {
            rotationHitCooldown = ROTATION_HIT_DELAY;
            rotationHits++;
        }
    }

    private void readTarget() {
        targetX = magePose.groundX();
        targetY = magePose.groundY();
    }

    private void trySpawn() {
        OrthographicCamera c = engine.getCamera();
        float width = c.viewportWidth * c.zoom, height = c.viewportHeight * c.zoom;
        engine.api().layers().cameraCenter(actorLayer, cameraCenter);
        float cx = cameraCenter.x, cy = cameraCenter.y;
        float[] b = geometry.image;
        float minX = Math.max(groundLimits.minX(), cx - width / 2 - b[0] + MonsterSpawn.SCREEN_MARGIN);
        float minY = Math.max(groundLimits.minY(), cy - height / 2 - b[1] + MonsterSpawn.SCREEN_MARGIN);
        float maxX = Math.min(groundLimits.maxX(), cx + width / 2 - b[2] - MonsterSpawn.SCREEN_MARGIN);
        float maxY = Math.min(groundLimits.maxY(), cy + height / 2 - b[3] - MonsterSpawn.SCREEN_MARGIN);
        float minimum = group == null
            ? Math.max(width * MonsterSpawn.MIN_WIDTH_FRACTION, brain.attackRange + geometry.radius)
            : Math.max(Math.min(width, height) * .18f, brain.attackRange + 40);
        if (minX < maxX && minY < maxY && spawnSearch.find(new ForestBounds(minX, minY, maxX, maxY),
                targetX, targetY, minimum, preferredSide, this)) {
            appear(spawnSearch.x, spawnSearch.y);
        } else {
            brain.deferSpawn();
            if (!spawnWarning) {
                spawnWarning = true;
                Gdx.app.log("Monster", "Spawn deferred: no fully visible position at the required distance; retrying once/second.");
            }
        }
    }

    private void appear(float x, float y) {
        instance = prepared.factory.spawn(x - geometry.footX, y - geometry.footY, actorLayer);
        try {
            bindVisualAndFootprint();
            brain.spawn(x, y, targetX);
            applyAnimation();
        } catch (RuntimeException | Error failure) {
            releaseInstance();
            brain.abortSpawn();
            throw failure;
        }
        spawnX = x;
        spawnY = y;
        spawnCount++;
    }

    private void bindVisualAndFootprint() {
        TransformFacade rootTransform = instance.root().transform();
        rootTransform.setScale(rootTransform.scaleX() * size, rootTransform.scaleY() * size);
        visual = instance.requireMember(kind.member);
        visualQuad = visual.quadDeform();
        tilt = new MonsterTilt(geometry.width, geometry.height,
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
    }

    boolean spawnNow() {
        if (disposed || brain.state != MonsterBrain.State.WAITING) return false;
        readTarget();
        trySpawn();
        return instance != null;
    }

    @Override public boolean accepts(float x, float y) {
        return groundLimits.contains(x, y) && (group == null || group.canSpawn(this, x, y));
    }
    float groundRadius() { return geometry.reachRadius; }

    private void syncPoseAndAnimation() {
        instance.root().transform().setPosition(brain.x - geometry.footX, brain.y - geometry.footY);
        applyAnimation();
    }

    private void applyAnimation() {
        boolean looping = brain.state.loops();
        if (appliedRevision != brain.revision) {
            AnimationDefinition clip = prepared.clip(brain.state, brain.attackVariant);
            visual.animation().play(clip.assetId(), clip.currentClip()).setLoop(looping).pause();
            appliedRevision = brain.revision;
        }
        // Hold the final image during recovery. The brain owns the playback clock.
        float time = brain.elapsed;
        if (!looping) {
            float duration = prepared.duration(brain.state, brain.attackVariant);
            time = Math.min(time, duration - .0001f);
        }
        visual.animation().setStateTime(time);
        // Authored images face left.
        visual.sprite().setFlip(!brain.left, false);
    }

    @Override public void emitted(float x, float y, boolean left, float ageWithinUpdate) {
        if (retireIfInvalid()) return;
        Flight flight = flights.obtain();
        SpellCalibration spell = mageEffects.spell();
        flight.jet.reset(++nextShotId, x, y, left, spell.speed(), spell.life(), spell.emission(), spell.endSpeed(), spell.halfLength());
        flight.first = true;
        flight.initialAge = ageWithinUpdate;
        shots.add(flight);
    }

    PreparedMonster prepared() { return prepared; }
    EntityRef visual() { return visual; }
    GameObjectInstance instance() { return instance; }
    int activeShots() { return shots.size; }
    float tiltDegrees() { return tilt == null ? 0 : tilt.degrees; }

    private void finishDisappearance() {
        if (instance == null) return;
        if (group != null) group.disappeared(brain.x, brain.y);
        releaseInstance();
    }

    private void releaseInstance() {
        if (instance != null) instance.despawn();
        instance = null;
        visual = null;
        tilt = null;
        visualQuad = null;
        appliedRevision = -1;
    }

    void dispose() {
        if (disposed) return;
        disposed = true;
        brain.cancel();
        if (group == null) mageEffects.setSpellListener(null);
        flights.freeAll(shots);
        shots.clear();
        releaseInstance();
        prepared = null;
    }

    private static final class Flight {
        final SpellJet jet = new SpellJet();
        float initialAge;
        boolean first;
    }
}
