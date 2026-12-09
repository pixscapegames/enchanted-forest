package games.pixscape.enchantedforest;

/** Input and locomotion state only: no renderer, asset lookups or per-frame allocations. */
final class MageLocomotion {
    static final int RIGHT = 1, LEFT = 2, UP = 4, DOWN = 8;
    private static final float DIAGONAL = (float) (1.0 / Math.sqrt(2.0));

    enum Clip {
        IDLE("mage_idle"), WALK("mage_right"), WALK_UP("mage_walk_up"),
        WALK_DOWN("mage_walk_down"), IDLE_UP("mage_idle_up"), IDLE_DOWN("mage_idle_down"),
        ROT_UP("mage_rot_up"), ROT_DOWN("mage_rot_down");
        final String assetName;
        Clip(String assetName) { this.assetName = assetName; }
    }
    enum State { IDLE, WALK, PIVOT }

    private final float upDuration, downDuration;
    private int previousKeys;
    private boolean waitForRelease;
    private int observedDirection = RIGHT;
    private boolean observedMoving;
    private float turnStartAngle, turnStartTime, turnTargetX, turnTargetY;
    int facing = RIGHT;
    int pivotSource = RIGHT, pivotTarget = RIGHT;
    State state = State.IDLE;
    Clip clip = Clip.IDLE;
    boolean flip, reverse;
    float pivotTime, dx, dy;
    int revision;

    MageLocomotion(float upDuration, float downDuration) {
        if (!(upDuration > 0) || !(downDuration > 0)) {
            throw new IllegalArgumentException("Mage pivot durations must be positive");
        }
        this.upDuration = upDuration;
        this.downDuration = downDuration;
    }

    void suspend() {
        waitForRelease = true;
        previousKeys = 0;
        dx = dy = 0;
        normal(false, facing);
    }

    void beginAction(int direction) {
        normal(false, direction);
        dx = dy = 0;
        observedDirection = direction;
        waitForRelease = false;
    }

    void observeDuringAction(int keys) {
        int x = ((keys & RIGHT) != 0 ? 1 : 0) - ((keys & LEFT) != 0 ? 1 : 0);
        int y = ((keys & UP) != 0 ? 1 : 0) - ((keys & DOWN) != 0 ? 1 : 0);
        int active = (x > 0 ? RIGHT : x < 0 ? LEFT : 0) | (y > 0 ? UP : y < 0 ? DOWN : 0);
        int pressed = keys & ~previousKeys & active;
        observedMoving = active != 0;
        if (active != 0) observedDirection = chooseDirection(pressed != 0 ? pressed : active, observedDirection);
        previousKeys = keys;
    }

    void finishAction(int keys) {
        // Resolve current input immediately, without restoring an interrupted pivot.
        if (observedMoving) normal(false, observedDirection);
        update(keys, 0);
    }

    void update(int keys, float delta) {
        float previousDx = dx, previousDy = dy;
        float previousPivotTime = pivotTime;
        dx = dy = 0;
        if (waitForRelease) {
            if (keys == 0) waitForRelease = false;
            previousKeys = 0;
            return;
        }
        int x = ((keys & RIGHT) != 0 ? 1 : 0) - ((keys & LEFT) != 0 ? 1 : 0);
        int y = ((keys & UP) != 0 ? 1 : 0) - ((keys & DOWN) != 0 ? 1 : 0);
        int active = (x > 0 ? RIGHT : x < 0 ? LEFT : 0) | (y > 0 ? UP : y < 0 ? DOWN : 0);
        int pressed = keys & ~previousKeys & active;
        previousKeys = keys;
        if (active == 0) {
            normal(false, facing);
            return;
        }
        float factor = x != 0 && y != 0 ? DIAGONAL : 1f;
        dx = x * factor;
        dy = y * factor; // OrthographicCamera's unchanged default is Y-up.
        int target = chooseDirection(pressed != 0 ? pressed : active, facing);
        if (state == State.PIVOT) {
            if (target != pivotTarget) {
                normal(true, target); // Cancel the old transition, with no deferred callback.
            } else {
                pivotTime += delta;
            }
        } else if (horizontal(facing) != horizontal(target)) {
            // Turn from the actual travel vector, including a previous diagonal.
            // Starting from idle has no momentum: move along the requested vector immediately.
            boolean wasMoving = state == State.WALK && (previousDx != 0 || previousDy != 0);
            turnStartAngle = angle(wasMoving ? previousDx : dx, wasMoving ? previousDy : dy);
            turnStartTime = 0;
            turnTargetX = dx;
            turnTargetY = dy;
            pivotSource = facing;
            pivotTarget = target;
            reverse = !horizontal(facing);
            int vertical = reverse ? facing : target;
            flip = (reverse ? target : facing) == LEFT;
            clip = vertical == UP ? Clip.ROT_UP : Clip.ROT_DOWN;
            state = State.PIVOT;
            pivotTime = delta;
            facing = target;
            revision++;
        } else {
            normal(true, target);
        }
        if (state == State.PIVOT) {
            float duration = clip == Clip.ROT_UP ? upDuration : downDuration;
            if (pivotTime >= duration) {
                normal(true, target);
            } else {
                // An axis may be released while the visual target stays the same.
                // Retarget from the current tangent over the remaining animation time.
                if (dx != turnTargetX || dy != turnTargetY) {
                    turnStartAngle = angle(previousDx, previousDy);
                    turnStartTime = previousPivotTime;
                    turnTargetX = dx;
                    turnTargetY = dy;
                }
                float fraction = (pivotTime - turnStartTime) / (duration - turnStartTime);
                float arc = angle(turnTargetX, turnTargetY) - turnStartAngle;
                if (arc > Math.PI) arc -= (float) (2 * Math.PI);
                if (arc < -Math.PI) arc += (float) (2 * Math.PI);
                float heading = turnStartAngle + arc * fraction;
                dx = (float) Math.cos(heading);
                dy = (float) Math.sin(heading);
            }
        }
    }

    private static float angle(float x, float y) { return (float) Math.atan2(y, x); }

    private static int chooseDirection(int candidates, int current) {
        if ((candidates & current) != 0) return current;
        if ((candidates & UP) != 0) return UP;
        if ((candidates & DOWN) != 0) return DOWN;
        return (candidates & RIGHT) != 0 ? RIGHT : LEFT;
    }

    private static boolean horizontal(int direction) { return direction == LEFT || direction == RIGHT; }

    private void normal(boolean moving, int direction) {
        Clip next = direction == UP ? (moving ? Clip.WALK_UP : Clip.IDLE_UP)
            : direction == DOWN ? (moving ? Clip.WALK_DOWN : Clip.IDLE_DOWN)
            : moving ? Clip.WALK : Clip.IDLE;
        State nextState = moving ? State.WALK : State.IDLE;
        if (clip != next || state != nextState) revision++;
        facing = direction;
        state = nextState;
        clip = next;
        flip = direction == LEFT;
        reverse = false;
        pivotTime = 0;
    }
}
