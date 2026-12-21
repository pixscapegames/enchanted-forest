package games.pixscape.enchantedforest.forest.mage;

import games.pixscape.enchantedforest.forest.animation.AnimationSpeed;
import games.pixscape.enchantedforest.forest.mage.MageActions.Action;
import games.pixscape.enchantedforest.forest.mage.MageLocomotion.Clip;
import games.pixscape.enchantedforest.forest.terrain.ForestBounds;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.engine.PixscapeEngine;

import static games.pixscape.enchantedforest.forest.mage.MageLocomotion.LEFT;
import static games.pixscape.enchantedforest.forest.mage.MageLocomotion.RIGHT;

/** Coordinates movement, exclusive actions and hurt for the authored mage. */
public final class MageController {
    static final float MOVE_SPEED = MageLocomotion.PIXELS_PER_CLIP_SECOND * AnimationSpeed.mage();
    static final int MAX_HEALTH = 10;

    private final EntityRef mage;
    private final MagePose transform;
    private final MageAnimations animations;
    private final MageLocomotion motion;
    private final MageActions actions;
    private final MageHit hit;
    private final MageEffects effects;
    private final MageIntent replayIntent = new MageIntent();
    private int health = MAX_HEALTH;
    private int lastHorizontal = RIGHT;

    // Step results read by effects and the entire monster group.
    private float rotationStartX, rotationStartY;
    private int staffImpactDirection;
    private float walkDistance;

    MageController(PixscapeEngine engine) {
        this(engine, ForestBounds.fromGround(engine));
    }

    public MageController(PixscapeEngine engine, ForestBounds terrain) {
        mage = engine.api().entities().requireName("mage");
        transform = new MagePose(mage, terrain);
        animations = new MageAnimations(engine, mage);
        motion = new MageLocomotion(animations.duration(Clip.ROT_UP), animations.duration(Clip.ROT_DOWN));
        actions = animations.createActions();
        hit = new MageHit(animations.hurtDuration());
        effects = new MageEffects(engine.api(), mage, transform);
        animations.showLocomotion(motion);
    }

    /** Availability for gestures. MageActions still requires a fresh, unlocked press. */
    boolean canStartAction() {
        return !hit.active && actions.current() == Action.NONE;
    }

    /** Recorded masks use the same decoder as live input. */
    void update(float seconds, int directions) {
        update(seconds, directions, 0);
    }

    void update(float seconds, int directions, int buttons) {
        update(seconds, replayIntent.set(directions, buttons));
    }

    void update(float seconds, MageIntent intent) {
        walkDistance = 0;
        staffImpactDirection = 0;
        if (!mage.exists()) {
            dispose();
            return;
        }

        rotationStartX = transform.x();
        rotationStartY = transform.y();
        effects.removeFinishedSpells();

        if (hit.active) {
            updateHurt(seconds, intent);
        } else if (actions.update(seconds, intent.buttons)) {
            applyActionStep(intent);
        } else {
            updateLocomotion(seconds, intent);
        }
    }

    private void updateHurt(float seconds, MageIntent intent) {
        // The hit locked the buttons. Only directions are observed until recovery.
        motion.observeDuringAction(intent);
        hit.update(seconds * AnimationSpeed.mage());
        transform.moveBy(hit.dx, hit.dy);
        if (hit.active) animations.showHurt(hit.elapsed);
        else resumeLocomotion(intent);
    }

    private void applyActionStep(MageIntent intent) {
        if (actions.started != Action.NONE) startAction(actions.started, intent);
        // The observed direction is for recovery. Facing stays fixed throughout the action.
        motion.observeDuringAction(intent);

        if (actions.rotationStep > 0) {
            float distance = MOVE_SPEED * actions.rotationStep * intent.scale;
            transform.moveBy(intent.x * distance, intent.y * distance);
        }
        // Shots leave the hand immediately. Only attached effects follow the next camera move.
        if (actions.emit) effects.emit(motion.facing == LEFT, actions.emissionAge);
        // Keep the published contact even if another enemy interrupts this step.
        if (actions.staffImpact) staffImpactDirection = motion.facing == LEFT ? -1 : 1;

        if (actions.ended != Action.NONE) {
            stopActionEffects();
            resumeLocomotion(intent);
            return;
        }
        animations.showAction(actions.current(), (float) actions.elapsed);
    }

    private void startAction(Action action, MageIntent intent) {
        // Only a staff strike can turn on the same step as the press.
        if (action == Action.STAFF && intent.x != 0) lastHorizontal = intent.x < 0 ? LEFT : RIGHT;
        int facing = action == Action.ROTATION ? motion.facing : lastHorizontal;
        motion.beginAction(facing);
        animations.startAction(action, facing == LEFT);
        if (action == Action.ROTATION) effects.startVortex();
        if (action == Action.INCANTATION) effects.startIncantation();
    }

    private void resumeLocomotion(MageIntent intent) {
        // Restore the observed direction now. Movement resumes on the next step.
        motion.finishAction(intent);
        rememberHorizontal();
        animations.showLocomotion(motion);
    }

    private void updateLocomotion(float seconds, MageIntent intent) {
        motion.update(intent, seconds * AnimationSpeed.mage());
        rememberHorizontal();
        if (motion.state != MageLocomotion.State.IDLE) {
            // The trail checks distance against the path length, even on a curved step.
            walkDistance = MOVE_SPEED * seconds;
            transform.moveBy(motion.moveX, motion.moveY);
        }
        animations.showLocomotion(motion);
    }

    private void rememberHorizontal() {
        if (motion.facing == RIGHT || motion.facing == LEFT) lastHorizontal = motion.facing;
    }

    public boolean receiveHit(float awayX, float awayY) {
        if (!mage.exists() || !hit.start(awayX, awayY)) return false;
        endWalk();
        health = Math.max(0, health - 1);
        interruptAction();
        if (Math.abs(awayX) > .001f) lastHorizontal = awayX > 0 ? LEFT : RIGHT;
        motion.beginAction(lastHorizontal);
        animations.startHurt(lastHorizontal == LEFT);
        return true;
    }

    void cancelAction() {
        staffImpactDirection = 0;
        endWalk();
        hit.cancel();
        interruptAction();
        motion.beginAction(motion.facing);
        if (mage.exists()) animations.restartLocomotion(motion);
    }

    private void interruptAction() {
        actions.cancel();
        stopActionEffects();
    }

    private void stopActionEffects() {
        effects.stopVortex();
        effects.stopIncantation();
    }

    /** Place attached effects once, after camera follow and before the World advances. */
    public void syncEffects() {
        if (walkDistance > 0 && mage.exists()) {
            effects.followWalk(transform.x() - rotationStartX, transform.y() - rotationStartY, walkDistance);
            walkDistance = 0;
        } else {
            endWalk();
        }
        Action action = actions.current();
        if (action == Action.ROTATION) {
            effects.updateVortex(animations.stateTime());
        } else if (action == Action.INCANTATION) {
            effects.updateIncantation(motion.facing == LEFT, animations.stateTime(), animations.incantationFps());
        }
    }

    private void endWalk() {
        walkDistance = 0;
        effects.finishTrail();
    }

    public void suspend() {
        endWalk();
        actions.suspend();
        if (!canStartAction()) return;
        motion.suspend();
        animations.showLocomotion(motion);
    }

    public void dispose() {
        walkDistance = 0;
        hit.cancel();
        actions.cancel();
        effects.dispose();
    }

    public EntityRef actor() { return mage; }
    public MagePose transform() { return transform; }
    public MageEffects effects() { return effects; }
    public int health() { return health; }
    public float incantationStep() { return actions.incantationStep; }
    public int staffImpactDirection() { return staffImpactDirection; }
    boolean isHurt() { return hit.active; }
    public boolean rotationContactActive() { return actions.rotationStep > 0; }

    public float rotationStartX() { return rotationStartX; }
    public float rotationStartY() { return rotationStartY; }

    public static int maxHealth() { return MAX_HEALTH; }
}
