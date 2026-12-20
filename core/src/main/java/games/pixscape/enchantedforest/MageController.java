package games.pixscape.enchantedforest;

import games.pixscape.runtime.api.AnimationClipInfo;
import games.pixscape.runtime.api.AnimationDefinition;
import games.pixscape.runtime.api.AnimationFacade;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.api.SpriteFacade;
import games.pixscape.runtime.engine.PixscapeEngine;

/** Applies player intent to the authored mage, its animations and effects. */
final class MageController {
    // World units (Pixscape pixels) per second; the authored mage is about 128 x 170 units.
    static final float MOVE_SPEED = MageLocomotion.PIXELS_PER_CLIP_SECOND * AnimationSpeed.MAGE;
    static final int MAX_HEALTH = 10;
    private int health = MAX_HEALTH;
    final GameProgress progress;

    private final AnimationDefinition[] definitions = new AnimationDefinition[MageLocomotion.Clip.values().length];
    private final AnimationFacade animation;
    private final SpriteFacade sprite;
    private final MagePose transform;
    private final MageLocomotion motion;
    private final MageIntent replayIntent = new MageIntent();
    private final EntityRef mage;
    private final MageActions actions;
    private final MageEffects effects;
    private final AnimationDefinition spell, rotation, hurt, incantation, staff;
    private final MageHit hit;
    private int lastHorizontal = MageLocomotion.RIGHT;
    private boolean actionFlip;
    private int staffImpactDirection;
    private int appliedRevision = -1;
    float rotationStartX, rotationStartY;
    private float walkDistance;

    MageController(PixscapeEngine engine) {
        this(engine, new GameProgress(), ForestBounds.fromGround(engine));
    }

    MageController(PixscapeEngine engine, GameProgress progress, ForestBounds terrain) {
        this.progress = progress;
        mage = engine.api().entities().requireName("mage");
        animation = mage.animation();
        sprite = mage.sprite();
        transform = new MagePose(mage, terrain);
        if (!animation.exists() || !sprite.exists()) {
            throw new IllegalStateException("Entity 'mage' must be an animated sprite");
        }
        for (MageLocomotion.Clip key : MageLocomotion.Clip.values()) {
            definitions[key.ordinal()] = requireClip(engine, key.assetName);
        }
        motion = new MageLocomotion(duration(MageLocomotion.Clip.ROT_UP), duration(MageLocomotion.Clip.ROT_DOWN));
        spell = requireClip(engine, "mage_spell");
        rotation = requireClip(engine, "mage_rotation");
        incantation = requireClip(engine, "mage_incantations");
        staff = requireClip(engine, "mage_baton");
        AnimationClipInfo staffClip = staff.defaultClipInfo();
        if (staffClip.start() != 0 || staffClip.end() != 15) {
            throw new IllegalStateException("Reinspect mage_baton contact marker for the changed clip");
        }
        hurt = requireClip(engine, "mage_hurt");
        hit = new MageHit(hurt.defaultClipInfo().duration());
        AnimationClipInfo spellClip = spell.defaultClipInfo();
        if (spellClip.start() != 0 || spellClip.end() < MageEffects.RELEASE_FRAME) {
            throw new IllegalStateException("Reinspect mage_spell release marker for the changed clip");
        }
        // Keep projectile age in world seconds, even when the casting clip is faster.
        float spellFps = spell.fps() * AnimationSpeed.MAGE;
        float staffFps = staff.fps() * AnimationSpeed.MAGE;
        actions = new MageActions(spellClip.frameCount() / spellFps, MageEffects.RELEASE_FRAME / spellFps,
            staffClip.frameCount() / staffFps, MageActions.STAFF_CONTACT_FRAME / staffFps);
        effects = new MageEffects(engine, mage, transform);
        applyAnimation();
    }

    boolean canStartAction() {
        return !hit.active && actions.action == 0;
    }

    /** Recorded masks use the same decoder as live input. */
    void update(float delta, int directions) {
        update(delta, directions, 0);
    }

    void update(float delta, int directions, int buttons) {
        update(delta, replayIntent.set(directions, buttons));
    }

    void update(float delta, MageIntent intent) {
        walkDistance = 0;
        staffImpactDirection = 0;
        if (!mage.exists()) { dispose(); return; }
        rotationStartX = transform.x(); rotationStartY = transform.y();
        effects.update();
        if (hit.active) {
            // Inputs during hurt are observed for locomotion, but never queue another spell.
            actions.cancel();
            motion.observeDuringAction(intent);
            hit.update(delta * AnimationSpeed.MAGE);
            transform.moveBy(hit.dx, hit.dy);
            if (hit.active) animation.setStateTime(hit.elapsed);
            else {
                finishAction(intent);
            }
            return;
        }
        boolean wasActing = actions.action != 0;
        actions.update(delta, intent.buttons);
        if (actions.started != 0) startAction(intent);
        if (wasActing || actions.started != 0) {
            motion.observeDuringAction(intent);
            if (actions.rotationStep > 0) {
                float distance = MOVE_SPEED * actions.rotationStep * intent.scale;
                transform.moveBy(intent.x * distance, intent.y * distance);
            }
            if (actions.emit) effects.emit(actionFlip, actions.emissionAge);
            // Publish for the whole group, even if a later enemy hurts the mage in this tick.
            if (actions.staffImpact) staffImpactDirection = actionFlip ? -1 : 1;
            if (actions.ended != 0) {
                effects.stopVortex();
                effects.stopIncantation();
                finishAction(intent);
            } else {
                float time = actions.action == MageActions.ROTATION
                    ? MageActions.rotationTime((float) actions.elapsed) : (float) actions.elapsed;
                // Rotation and incantation still last five world seconds.
                time *= AnimationSpeed.MAGE;
                if (actions.action == MageActions.STAFF) {
                    // Like pivots, sample inside the frame. Dividing by a rounded 1/fps
                    // in Runtime can otherwise show the previous pose at exact contact.
                    int frame = (int) (time * staff.fps());
                    time = (frame + .25f) / staff.fps();
                }
                animation.setStateTime(time);
                syncEffects();
            }
            return;
        }
        updateLocomotion(intent, delta);
    }

    private void updateLocomotion(MageIntent intent, float worldSeconds) {
        motion.update(intent, worldSeconds * AnimationSpeed.MAGE);
        rememberHorizontal();
        if (motion.state != MageLocomotion.State.IDLE) {
            // The trail checks distance against the path length, even on a curved step.
            walkDistance = MOVE_SPEED * worldSeconds;
            transform.moveBy(motion.moveX, motion.moveY);
        }
        applyAnimation();
    }

    private void startAction(MageIntent intent) {
        boolean striking = actions.started == MageActions.STAFF;
        // Only the staff can change horizontal aim on the same step as the press.
        if (striking && intent.x != 0) {
            lastHorizontal = intent.x < 0 ? MageLocomotion.LEFT : MageLocomotion.RIGHT;
        }
        int facing = actions.started == MageActions.ROTATION ? motion.facing : lastHorizontal;
        motion.beginAction(facing);
        actionFlip = facing == MageLocomotion.LEFT;
        AnimationDefinition def = striking ? staff : actions.started == MageActions.SPELL ? spell
            : actions.started == MageActions.ROTATION ? rotation : incantation;
        animation.play(def.assetId(), def.currentClip()).setLoop(!striking && actions.started != MageActions.SPELL).pause();
        // mage_baton faces right in source pixels. Runtime already mirrors the clip itself.
        sprite.setFlip(actionFlip ^ (striking && def.defaultClipInfo().flipX()), false);
        appliedRevision = -1;
        if (actions.started == MageActions.ROTATION) effects.startVortex();
        if (actions.started == MageActions.INCANTATION) effects.startIncantation(actionFlip);
    }

    private void finishAction(MageIntent intent) {
        motion.finishAction(intent);
        rememberHorizontal();
        applyAnimation();
    }

    void suspend() {
        endWalk();
        actions.suspend();
        if (actions.action != 0 || hit.active) return;
        motion.suspend();
        applyAnimation();
    }

    EntityRef actor() { return mage; }
    MagePose transform() { return transform; }
    MageEffects effects() { return effects; }
    int health() { return health; }
    int score() { return progress.gold; }
    int diamonds() { return progress.diamonds; }
    float incantationStep() { return actions.incantationStep; }
    int staffImpactDirection() { return staffImpactDirection; }
    boolean isHurt() { return hit.active; }
    boolean rotationContactActive() { return actions.rotationStep > 0 && !hit.active; }
    void syncEffects() {
        // Use the actual step, including any slide along the terrain boundary.
        if (walkDistance > 0 && mage.exists()) {
            effects.followWalk(transform.x() - rotationStartX, transform.y() - rotationStartY, walkDistance);
            walkDistance = 0;
        } else {
            endWalk();
        }
        if (actions.action == MageActions.ROTATION)
            effects.updateVortex(animation.stateTime());
        if (actions.action == MageActions.INCANTATION)
            effects.updateIncantation(actionFlip, animation.stateTime(), incantation.fps());
    }

    private void endWalk() {
        walkDistance = 0;
        effects.finishTrail();
    }

    boolean receiveHit(float awayX, float awayY) {
        if (!mage.exists() || !hit.start(awayX, awayY)) return false;
        endWalk();
        health = Math.max(0, health - 1);
        actions.cancel();
        effects.stopVortex();
        effects.stopIncantation();
        int facing = Math.abs(awayX) > .001f
            ? (awayX > 0 ? MageLocomotion.LEFT : MageLocomotion.RIGHT) : lastHorizontal;
        motion.beginAction(facing);
        lastHorizontal = facing;
        animation.play(hurt.assetId(), hurt.currentClip()).setLoop(false).pause().setStateTime(0);
        sprite.setFlip(facing == MageLocomotion.LEFT, false);
        appliedRevision = -1;
        return true;
    }

    void cancelAction() {
        staffImpactDirection = 0;
        endWalk();
        hit.cancel();
        actions.cancel();
        effects.stopVortex();
        effects.stopIncantation();
        motion.beginAction(motion.facing);
        appliedRevision = -1;
        if (mage.exists()) applyAnimation();
    }

    void dispose() { walkDistance = 0; hit.cancel(); actions.cancel(); effects.dispose(); }

    private void rememberHorizontal() {
        if (motion.facing == MageLocomotion.RIGHT || motion.facing == MageLocomotion.LEFT)
            lastHorizontal = motion.facing;
    }

    private AnimationDefinition requireClip(PixscapeEngine engine, String name) {
        AnimationDefinition def = ForestAnimations.require(engine, name);
        if (!animation.hasAnimation(def.assetId(), def.currentClip())) {
            throw new IllegalStateException("Mage animation unavailable: " + name + "/" + def.currentClip());
        }
        return def;
    }

    private float duration(MageLocomotion.Clip key) {
        return definitions[key.ordinal()].defaultClipInfo().duration();
    }

    private void applyAnimation() {
        AnimationDefinition def = definitions[motion.clip.ordinal()];
        boolean pivot = motion.state == MageLocomotion.State.PIVOT;
        if (appliedRevision != motion.revision) {
            animation.play(def.assetId(), def.currentClip()).setLoop(!pivot);
            if (pivot) animation.pause();
            else animation.setFps(def.fps() * AnimationSpeed.MAGE);
            appliedRevision = motion.revision;
        }
        sprite.setFlip(motion.flip, false);
        if (pivot) {
            // Sample inside the frame to avoid rounding down at an exact frame boundary.
            int count = def.defaultClipInfo().frameCount();
            float fps = def.fps();
            int frame = Math.min((int) (motion.pivotTime * fps), count - 1);
            if (motion.reverse) frame = count - 1 - frame;
            animation.setStateTime((frame + 0.25f) / fps);
        }
    }
}
