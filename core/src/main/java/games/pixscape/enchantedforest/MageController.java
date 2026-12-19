package games.pixscape.enchantedforest;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import games.pixscape.runtime.animation.AnimationClipDef;
import games.pixscape.runtime.animation.AnimationDef;
import games.pixscape.runtime.api.AnimationFacade;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.api.SpriteFacade;
import games.pixscape.runtime.engine.PixscapeEngine;

/** Binds the locomotion model once to the authored mage and its existing animations. */
final class MageController {
    // World units (Pixscape pixels) per second; the authored mage is about 128 x 170 units.
    static final float MOVE_SPEED = 240f * AnimationSpeed.MAGE;
    static final int MAX_HEALTH = 10;
    private int health = MAX_HEALTH, score, diamonds;

    private final AnimationDef[] definitions = new AnimationDef[MageLocomotion.Clip.values().length];
    private final int[] frameCounts = new int[definitions.length];
    private final AnimationFacade animation;
    private final SpriteFacade sprite;
    private final MagePose transform;
    private final MageLocomotion motion;
    private final EntityRef mage;
    private final MageActions actions;
    private final MageEffects effects;
    private final AnimationDef spell, rotation, hurt, incantation, staff;
    private final MageHit hit;
    private int lastHorizontal = MageLocomotion.RIGHT;
    private boolean actionFlip;
    private int staffImpactDirection;
    private int appliedRevision = -1;
    float rotationStartX, rotationStartY;
    private float walkDistance;

    MageController(PixscapeEngine engine) {
        mage = engine.api().entities().requireName("mage");
        animation = mage.animation();
        sprite = mage.sprite();
        transform = new MagePose(mage);
        if (!animation.exists() || !sprite.exists()) {
            throw new IllegalStateException("Entity 'mage' must be an animated sprite");
        }
        for (MageLocomotion.Clip key : MageLocomotion.Clip.values()) {
            AnimationDef def = engine.getAnimationRegistry().getByName(key.assetName);
            if (def == null) throw new IllegalStateException("Missing mage animation: " + key.assetName);
            AnimationClipDef clip = def.clip(def.currentClip());
            if (clip == null || def.fps() <= 0) {
                throw new IllegalStateException("Invalid mage animation clip: " + key.assetName + "/" + def.currentClip());
            }
            definitions[key.ordinal()] = def;
            frameCounts[key.ordinal()] = Math.abs(clip.end() - clip.start()) + 1;
            // Validate ownership and prepared atlas bindings now, not at the first keypress.
            try {
                animation.setAnimation(def.assetId());
            } catch (IllegalArgumentException ex) {
                throw new IllegalStateException("Mage animation unavailable: " + key.assetName, ex);
            }
        }
        motion = new MageLocomotion(duration(MageLocomotion.Clip.ROT_UP), duration(MageLocomotion.Clip.ROT_DOWN));
        spell = requireAction(engine, "mage_spell");
        rotation = requireAction(engine, "mage_rotation");
        incantation = requireAction(engine, "mage_incantations");
        staff = requireAction(engine, "mage_baton");
        AnimationClipDef staffClip = staff.clip(staff.currentClip());
        if (staffClip.start() != 0 || staffClip.end() != 15)
            throw new IllegalStateException("Reinspect mage_baton contact marker for the changed clip");
        hurt = requireAction(engine, "mage_hurt");
        AnimationClipDef hurtClip = hurt.clip(hurt.currentClip());
        hit = new MageHit((Math.abs(hurtClip.end() - hurtClip.start()) + 1) / hurt.fps());
        AnimationClipDef clip = spell.clip(spell.currentClip());
        int count = Math.abs(clip.end() - clip.start()) + 1;
        if (clip.start() != 0 || clip.end() < MageEffects.RELEASE_FRAME)
            throw new IllegalStateException("Reinspect mage_spell release marker for the changed clip");
        // Keep projectile age in world seconds, even when the casting clip is faster.
        float spellFps = spell.fps() * AnimationSpeed.MAGE;
        float staffFps = staff.fps() * AnimationSpeed.MAGE;
        actions = new MageActions(count / spellFps, MageEffects.RELEASE_FRAME / spellFps,
            (staffClip.end() + 1) / staffFps, MageActions.STAFF_CONTACT_FRAME / staffFps);
        effects = new MageEffects(engine, mage, transform);
        applyAnimation();
    }

    void update(float delta, MageTouchInput touch) {
        int keys = (Gdx.input.isKeyPressed(Input.Keys.RIGHT) ? MageLocomotion.RIGHT : 0)
            | (Gdx.input.isKeyPressed(Input.Keys.LEFT) ? MageLocomotion.LEFT : 0)
            | (Gdx.input.isKeyPressed(Input.Keys.UP) ? MageLocomotion.UP : 0)
            | (Gdx.input.isKeyPressed(Input.Keys.DOWN) ? MageLocomotion.DOWN : 0);
        int buttons = (Gdx.input.isKeyPressed(Input.Keys.SPACE) ? MageActions.SPELL : 0)
            | (Gdx.input.isKeyPressed(Input.Keys.ENTER) ? MageActions.ROTATION : 0)
            | (Gdx.input.isKeyPressed(Input.Keys.BACKSPACE) ? MageActions.INCANTATION : 0)
            | (Gdx.input.isKeyPressed(Input.Keys.B) ? MageActions.STAFF : 0);
        if (touch != null) {
            keys |= touch.pollDirection();
            buttons |= touch.pollAction(System.nanoTime(), !hit.active && actions.action == 0);
        }
        update(delta, keys, buttons);
    }

    /** Also used by the desktop integration check to supply deterministic input. */
    void update(float delta, int keys) {
        update(delta, keys, 0);
    }

    void update(float delta, int keys, int buttons) {
        walkDistance = 0;
        staffImpactDirection = 0;
        if (!mage.exists()) { dispose(); return; }
        rotationStartX = transform.x(); rotationStartY = transform.y();
        effects.update();
        if (hit.active) {
            // Inputs during hurt are observed for locomotion, but never queue another spell.
            actions.cancel();
            motion.observeDuringAction(keys);
            hit.update(delta * AnimationSpeed.MAGE);
            transform.moveBy(hit.dx, hit.dy);
            if (hit.active) animation.setStateTime(hit.elapsed);
            else {
                motion.finishAction(keys);
                rememberHorizontal();
                applyAnimation();
            }
            return;
        }
        boolean wasActing = actions.action != 0;
        actions.update(delta, buttons);
        if (actions.started != 0) {
            boolean striking = actions.started == MageActions.STAFF;
            if (striking) {
                int horizontal = keys & (MageLocomotion.LEFT | MageLocomotion.RIGHT);
                if (horizontal == MageLocomotion.LEFT || horizontal == MageLocomotion.RIGHT)
                    lastHorizontal = horizontal;
            }
            int facing = actions.started == MageActions.ROTATION ? motion.facing : lastHorizontal;
            motion.beginAction(facing);
            actionFlip = facing == MageLocomotion.LEFT;
            AnimationDef def = striking ? staff : actions.started == MageActions.SPELL ? spell
                : actions.started == MageActions.ROTATION ? rotation : incantation;
            animation.play(def.assetId(), def.currentClip()).setLoop(!striking && actions.started != MageActions.SPELL).pause();
            // mage_baton faces right in source pixels. Runtime already mirrors the clip itself.
            sprite.setFlip(actionFlip ^ (striking && def.clip(def.currentClip()).flipX()), false);
            appliedRevision = -1;
            if (actions.started == MageActions.ROTATION) effects.startVortex();
            if (actions.started == MageActions.INCANTATION) effects.startIncantation(actionFlip);
        }
        if (wasActing || actions.started != 0) {
            motion.observeDuringAction(keys);
            if (actions.rotationStep > 0) {
                int dx = ((keys & MageLocomotion.RIGHT) != 0 ? 1 : 0) - ((keys & MageLocomotion.LEFT) != 0 ? 1 : 0);
                int dy = ((keys & MageLocomotion.UP) != 0 ? 1 : 0) - ((keys & MageLocomotion.DOWN) != 0 ? 1 : 0);
                float distance = MOVE_SPEED * actions.rotationStep * (dx != 0 && dy != 0 ? .70710678f : 1);
                transform.moveBy(dx * distance, dy * distance);
            }
            if (actions.emit) effects.emit(actionFlip, actions.emissionAge);
            // Publish for the whole group, even if a later enemy hurts the mage in this tick.
            if (actions.staffImpact) staffImpactDirection = actionFlip ? -1 : 1;
            if (actions.ended != 0) {
                effects.stopVortex();
                effects.stopIncantation();
                motion.finishAction(keys);
                rememberHorizontal();
                applyAnimation();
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
        motion.update(keys, delta * AnimationSpeed.MAGE);
        rememberHorizontal();
        if (motion.dx != 0 || motion.dy != 0) {
            walkDistance = MOVE_SPEED * delta;
            transform.moveBy(motion.dx * MOVE_SPEED * delta, motion.dy * MOVE_SPEED * delta);
        }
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
    int score() { return score; }
    void collectGold(int points) { score += points; }
    int diamonds() { return diamonds; }
    void collectDiamonds(int amount) { diamonds += amount; }
    float incantationStep() { return actions.incantationStep; }
    int staffImpactDirection() { return staffImpactDirection; }
    boolean isHurt() { return hit.active; }
    boolean rotationContactActive() { return actions.rotationStep > 0 && !hit.active; }
    void syncEffects() {
        // The camera has now constrained the same step used for swept rotation contact.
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

    private AnimationDef requireAction(PixscapeEngine engine, String name) {
        AnimationDef def = engine.getAnimationRegistry().getByName(name);
        if (def == null || def.fps() <= 0 || def.clip(def.currentClip()) == null)
            throw new IllegalStateException("Missing mage action: " + name);
        animation.setAnimation(def.assetId());
        return def;
    }

    private float duration(MageLocomotion.Clip key) {
        return frameCounts[key.ordinal()] / definitions[key.ordinal()].fps();
    }

    private void applyAnimation() {
        AnimationDef def = definitions[motion.clip.ordinal()];
        boolean pivot = motion.state == MageLocomotion.State.PIVOT;
        if (appliedRevision != motion.revision) {
            animation.play(def.assetId(), def.currentClip()).setLoop(!pivot);
            if (pivot) animation.pause();
            else animation.setFps(def.fps() * AnimationSpeed.MAGE);
            appliedRevision = motion.revision;
        }
        sprite.setFlip(motion.flip, false);
        if (pivot) {
            // 0.2.5 resolves a paused animation after setStateTime invalidates its frame.
            // Sample this instance only; never change a shared clip or the world's delta.
            int count = frameCounts[motion.clip.ordinal()];
            int frame = Math.min((int) (motion.pivotTime * def.fps()), count - 1);
            if (motion.reverse) frame = count - 1 - frame;
            animation.setStateTime((frame + 0.25f) / def.fps());
        }
    }
}
