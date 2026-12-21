package games.pixscape.enchantedforest.forest.mage;

/** Resolves facing, travel direction and animation without moving the world entity. */
final class MageLocomotion {
    static final int RIGHT = 1, LEFT = 2, UP = 4, DOWN = 8;
    static final float PIXELS_PER_CLIP_SECOND = 240f;

    enum Clip {
        IDLE("mage_idle"), WALK("mage_right"), WALK_UP("mage_walk_up"),
        WALK_DOWN("mage_walk_down"), IDLE_UP("mage_idle_up"), IDLE_DOWN("mage_idle_down"),
        ROT_UP("mage_rot_up"), ROT_DOWN("mage_rot_down");
        final String assetName;
        Clip(String assetName) { this.assetName = assetName; }
    }
    enum State { IDLE, WALK, PIVOT }

    // Facing selects the pose. During a pivot the unit travel vector follows a curve.
    int facing = RIGHT;
    float dx, dy;
    float moveX, moveY; // Integrated displacement in world pixels for this step.
    State state = State.IDLE;
    Clip clip = Clip.IDLE;
    boolean flip, reverse;
    float pivotTime;
    int revision;

    private int previousDirections;
    private boolean waitForRelease;
    private int observedDirection = RIGHT;

    private final float upDuration, downDuration;
    private int arcDirections;
    private float segmentStartTime, segmentStartAngle, segmentArc;

    MageLocomotion(float upDuration, float downDuration) {
        if (!(upDuration > 0) || !(downDuration > 0)) {
            throw new IllegalArgumentException("Mage pivot durations must be positive");
        }
        this.upDuration = upDuration;
        this.downDuration = downDuration;
    }

    void update(MageIntent intent, float animationSeconds) {
        if (waitForRelease) {
            waitForRelease = intent.heldDirections != 0;
            return;
        }
        int target = chooseFacing(intent, facing);
        if (intent.activeDirections == 0) {
            stop(facing);
            return;
        }

        // Only a change of axis starts a pivot. A new facing during a pivot cancels it.
        if (state != State.PIVOT && horizontal(target) != horizontal(facing)) {
            beginPivot(target);
        }
        if (state == State.PIVOT && target == facing) {
            advancePivot(intent, animationSeconds);
        } else {
            walk(intent, target);
            moveStraight(animationSeconds);
        }
    }

    private int chooseFacing(MageIntent intent, int current) {
        // Releasing an opposite direction must not turn a held input into a new press.
        int pressed = intent.activeDirections & ~previousDirections;
        previousDirections = intent.heldDirections;
        int candidates = pressed != 0 ? pressed : intent.activeDirections;
        if (candidates == 0 || (candidates & current) != 0) return current;
        if ((candidates & UP) != 0) return UP;
        if ((candidates & DOWN) != 0) return DOWN;
        return (candidates & RIGHT) != 0 ? RIGHT : LEFT;
    }

    private static boolean horizontal(int direction) { return direction == LEFT || direction == RIGHT; }

    private void stop(int direction) {
        dx = dy = moveX = moveY = 0;
        Clip idle = direction == UP ? Clip.IDLE_UP : direction == DOWN ? Clip.IDLE_DOWN : Clip.IDLE;
        setPose(State.IDLE, direction, idle);
    }

    private void walk(MageIntent intent, int direction) {
        dx = intent.x * intent.scale;
        dy = intent.y * intent.scale;
        Clip stride = direction == UP ? Clip.WALK_UP : direction == DOWN ? Clip.WALK_DOWN : Clip.WALK;
        setPose(State.WALK, direction, stride);
    }

    private void moveStraight(float animationSeconds) {
        moveX = dx * PIXELS_PER_CLIP_SECOND * animationSeconds;
        moveY = dy * PIXELS_PER_CLIP_SECOND * animationSeconds;
    }

    private void setPose(State next, int direction, Clip nextClip) {
        if (clip != nextClip) revision++; // A horizontal flip keeps the playback phase.
        state = next;
        clip = nextClip;
        facing = direction;
        flip = direction == LEFT;
        reverse = false;
        pivotTime = 0;
    }

    private void beginPivot(int target) {
        // The two clips turn from horizontal to vertical. Play backwards on the way out.
        reverse = horizontal(target);
        int vertical = reverse ? facing : target;
        flip = (reverse ? target : facing) == LEFT;
        clip = vertical == UP ? Clip.ROT_UP : Clip.ROT_DOWN;
        state = State.PIVOT;
        facing = target;
        arcDirections = 0;
        revision++;
    }

    private void advancePivot(MageIntent intent, float animationSeconds) {
        // Releasing one axis can change the path without changing the visual target.
        if (arcDirections != intent.activeDirections) planPivotArc(intent);
        float duration = clip == Clip.ROT_UP ? upDuration : downDuration;
        float arcSeconds = Math.min(animationSeconds, duration - pivotTime);
        double halfTurn = 0.5 * segmentArc * arcSeconds / (duration - segmentStartTime);
        float endTime = pivotTime + animationSeconds;
        if (endTime >= duration) {
            walk(intent, facing);
        } else {
            pivotTime = endTime;
            float progress = (pivotTime - segmentStartTime) / (duration - segmentStartTime);
            float heading = segmentStartAngle + segmentArc * progress;
            dx = (float) Math.cos(heading);
            dy = (float) Math.sin(heading);
        }

        if (halfTurn == 0) {
            moveStraight(animationSeconds);
            return;
        }
        integrateTurn(halfTurn, arcSeconds, animationSeconds - arcSeconds);
    }

    private void integrateTurn(double halfTurn, float arcSeconds, float straightSeconds) {
        // The chord points halfway through the turn. Rotate the final tangent back
        // by half the sweep and add any remaining straight travel along that tangent.
        double sine = Math.sin(halfTurn);
        double chord = PIXELS_PER_CLIP_SECOND * (double) arcSeconds * (sine / halfTurn);
        double along = chord * Math.cos(halfTurn) + PIXELS_PER_CLIP_SECOND * straightSeconds;
        double across = chord * sine;
        moveX = (float) (dx * along + dy * across);
        moveY = (float) (dy * along - dx * across);
    }

    private void planPivotArc(MageIntent intent) {
        arcDirections = intent.activeDirections;
        segmentStartTime = pivotTime;
        float targetAngle = (float) Math.atan2(intent.y, intent.x);
        // From rest, move along the requested heading immediately. Otherwise keep the tangent.
        segmentStartAngle = dx == 0 && dy == 0 ? targetAngle : (float) Math.atan2(dy, dx);
        segmentArc = targetAngle - segmentStartAngle;
        if (segmentArc > Math.PI) segmentArc -= (float) (2 * Math.PI);
        if (segmentArc < -Math.PI) segmentArc += (float) (2 * Math.PI);
    }

    void suspend() {
        waitForRelease = true;
        previousDirections = 0;
        stop(facing);
    }

    void beginAction(int direction) {
        stop(direction);
        observedDirection = direction;
        waitForRelease = false;
    }

    void observeDuringAction(MageIntent intent) {
        observedDirection = chooseFacing(intent, observedDirection);
    }

    void finishAction(MageIntent intent) {
        // The final action step already chose the facing. Keep the idle-to-walk clip
        // transitions without reading the directions twice or starting another pivot.
        if (intent.activeDirections == 0) return;
        stop(observedDirection);
        walk(intent, observedDirection);
    }
}
