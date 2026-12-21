package games.pixscape.enchantedforest.forest.monsters;

import games.pixscape.enchantedforest.forest.terrain.ForestBounds;

import java.util.Random;

/** Ground-space decisions only. One owner of the monster's state and logical facing. */
final class MonsterBrain {
    static final float SPAWN_DELAY = 4, RETRY_SECONDS = 1, SPEED = 150;
    static final float MAX_SLOPE = .577350269f; // tan(30 degrees), for either horizontal direction.
    static final float CORRIDOR_HALF_WIDTH = 100, TURN_HYSTERESIS = 20;
    static final float ATTACK_GAP = 24, ATTACK_EXIT_MARGIN = 28;
    static final float MIN_ATTACK_DELAY = .4f, MAX_ATTACK_DELAY = .9f;
    static final float PURSUIT_DISTANCE = 600;
    static final int IDLE_REPETITIONS = 2;
    static final int MAX_HEALTH = 3;
    static final float HIT_RECOIL = 45f, STAFF_RECOIL = 65f, HIT_RECOIL_SECONDS = .18f;
    private static final float FACING_TOLERANCE = 5f;

    enum State {
        WAITING, APPEARING, CHASE, IDLE, ANGER, ATTACK, HURT, DEAD, DISAPPEARING, DONE;

        boolean loops() { return this == CHASE || this == IDLE; }
        boolean freezesTilt() { return this == HURT || this == DEAD || this == DISAPPEARING; }
    }

    State state = State.WAITING;
    float x, y, elapsed, wait, retry, movedX, movedY;
    final float attackRange;
    private final float appears, hurt, death, disappears, idle, anger;
    private final float[] attacks;
    final Random attackRandom = new Random();
    int attackVariant = -1;
    float attackDelay;
    boolean left, zigzag, blocked;
    boolean attackImpact;
    private boolean strikeAttempted;
    int health = MAX_HEALTH;
    private float recoilX, recoilY, recoilDistance;
    private int side;
    int revision;

    MonsterBrain(float appears, float attack, float attack2, float hurt, float disappears, float idle, float anger, float attackRange) {
        this(appears, new float[]{attack, attack2}, hurt, 0, disappears, idle, anger, attackRange);
    }
    MonsterBrain(float appears, float[] attacks, float hurt, float death, float disappears, float idle, float anger, float attackRange) {
        // The prepared type owns this read-only array. Only the variant and clock are per actor.
        this.attacks = attacks;
        this.appears = appears; this.hurt = hurt; this.death = death; this.disappears = disappears;
        this.idle = idle; this.anger = anger;
        this.attackRange = attackRange;
    }
    void spawn(float x, float y, float targetX) {
        if (state != State.WAITING) return;
        this.x = x; this.y = y;
        left = targetX < x;
        enter(State.APPEARING);
    }

    /** Undo the initial pose if binding a newly spawned hierarchy failed. */
    void abortSpawn() {
        if (state != State.APPEARING) return;
        x = y = 0;
        left = false;
        enter(State.WAITING);
    }

    boolean spawnDue() { return state == State.WAITING && wait >= SPAWN_DELAY && retry <= 0; }
    void deferSpawn() { retry = RETRY_SECONDS; }
    boolean touchable() { return state == State.CHASE || state == State.ATTACK || state == State.IDLE || state == State.ANGER; }
    boolean hit() { return hit(0, 0); }
    boolean hit(float awayX, float awayY) { return hit(awayX, awayY, HIT_RECOIL); }
    boolean hit(float awayX, float awayY, float distance) {
        if (!touchable()) return false;
        health--;
        recoilDistance = distance;
        float length = (float) Math.sqrt(awayX * awayX + awayY * awayY);
        recoilX = length > .001f ? awayX / length : 0;
        recoilY = length > .001f ? awayY / length : 0;
        attackImpact = false;
        zigzag = false;
        enter(State.HURT);
        return true;
    }

    void cancel() {
        attackImpact = false;
        enter(State.DONE);
    }

    private void enter(State next) {
        state = next;
        elapsed = 0;
        revision++; // Even two consecutive swings of the same kind restart their clip.
    }

    void update(float seconds, float targetX, float targetY, ForestBounds bounds) {
        update(seconds, targetX, targetY, bounds, false);
    }

    /** Waiting uses world seconds. All active states use clip seconds. */
    void update(float seconds, float targetX, float targetY, ForestBounds bounds, boolean heldByMagic) {
        movedX = movedY = 0;
        attackImpact = false;
        blocked = false;
        if (seconds <= 0 || state == State.DONE) return;
        if (state == State.WAITING) {
            wait += seconds;
            retry -= seconds;
            return;
        }

        // Advance at most one state per call. Each death pose gets its full duration.
        elapsed += seconds;
        switch (state) {
            case HURT:
                updateHurt(seconds, targetX, targetY, bounds, heldByMagic);
                return;
            case DEAD:
                if (elapsed >= death) enter(State.DISAPPEARING);
                return;
            case DISAPPEARING:
                if (elapsed >= disappears) enter(State.DONE);
                return;
            default:
                respondToMage(seconds, targetX, targetY, bounds, heldByMagic);
        }
    }

    private void updateHurt(float seconds, float targetX, float targetY, ForestBounds bounds, boolean heldByMagic) {
        float step = recoilDistance * (recoilProgress(elapsed) - recoilProgress(elapsed - seconds));
        float mx = recoilX * step, my = recoilY * step;
        float fraction = bounds.allowedFraction(x, y, mx, my);
        x += mx * fraction;
        y += my * fraction;

        if (elapsed < hurt) return;
        if (health == 0) {
            enter(death > 0 ? State.DEAD : State.DISAPPEARING);
            return;
        }
        // Recovery uses the distance after recoil.
        boolean tooFar = Math.hypot(targetX - x, targetY - y) > PURSUIT_DISTANCE;
        enter(heldByMagic || tooFar ? State.IDLE : State.CHASE);
    }

    private float recoilProgress(float time) {
        float t = Math.max(0, Math.min(1, time / HIT_RECOIL_SECONDS));
        return t * (2 - t);
    }

    private void respondToMage(float seconds, float targetX, float targetY, ForestBounds bounds, boolean heldByMagic) {
        float dx = targetX - x, dy = targetY - y;
        float distance = (float) Math.sqrt(dx * dx + dy * dy);
        boolean idleRequired = heldByMagic || distance > PURSUIT_DISTANCE;
        if (state == State.APPEARING) {
            if (elapsed >= appears) enter(idleRequired ? State.IDLE : State.CHASE);
        } else if (idleRequired) {
            updateIdle();
        } else if (state == State.IDLE || state == State.ANGER) {
            enter(State.CHASE);
        } else if (state == State.ATTACK) {
            updateAttack(dx, distance);
        } else if (distance <= attackRange + .01f) {
            beginAttack(dx);
        } else {
            pursue(seconds, targetX, dx, dy, distance, bounds);
        }
    }

    private void updateIdle() {
        if (state == State.IDLE) {
            if (elapsed >= idle * IDLE_REPETITIONS) enter(State.ANGER);
        } else if (state == State.ANGER) {
            if (elapsed >= anger) enter(State.IDLE);
        } else {
            zigzag = false;
            enter(State.IDLE);
        }
    }

    private void beginAttack(float dx) {
        // Draw once per swing, keeping the animation and recovery stable across frames.
        attackVariant = attackRandom.nextInt(attacks.length);
        attackDelay = MIN_ATTACK_DELAY + attackRandom.nextFloat() * (MAX_ATTACK_DELAY - MIN_ATTACK_DELAY);
        strikeAttempted = false;
        if (Math.abs(dx) > FACING_TOLERANCE) left = dx < 0;
        enter(State.ATTACK);
    }

    private void updateAttack(float dx, float distance) {
        float duration = attacks[attackVariant];
        boolean inReach = distance <= attackRange + ATTACK_EXIT_MARGIN;
        if (!strikeAttempted && elapsed >= duration * .5f) {
            // A miss consumes this swing too. A wound can still cancel a pending impact.
            strikeAttempted = true;
            attackImpact = inReach && (left ? dx <= FACING_TOLERANCE : dx >= -FACING_TOLERANCE);
        }
        if (elapsed < duration + attackDelay) return;
        if (inReach) beginAttack(dx);
        else enter(State.CHASE);
    }

    private void pursue(float dt, float targetX, float dx, float dy, float distance, ForestBounds bounds) {
        chooseApproach(targetX, dx, dy, bounds);
        float vx = zigzag ? side : dx / distance;
        float vy = zigzag ? Math.signum(dy) * MAX_SLOPE : dy / distance;
        // Keep the same normalization on both paths. Rounding affects the first contact.
        float norm = (float) Math.sqrt(vx * vx + vy * vy);
        vx /= norm;
        vy /= norm;
        float travel = travelUntilContact(SPEED * dt, dx, dy, distance, vx, vy);
        walkWithinBounds(vx * travel, vy * travel, bounds);
    }

    private void chooseApproach(float targetX, float dx, float dy, ForestBounds bounds) {
        float rise = Math.abs(dy);
        float limit = MAX_SLOPE * Math.abs(dx);
        if (zigzag && rise < limit * .85f) zigzag = false;
        if (!zigzag && rise > limit) {
            zigzag = true;
            if (Math.abs(dx) > TURN_HYSTERESIS) side = dx < 0 ? -1 : 1;
            else side = bounds.maxX() - x >= x - bounds.minX() ? 1 : -1;
        }
        if (!zigzag) return;

        // Keep one heading for the whole step, even when crossing the corridor.
        if (x >= targetX + CORRIDOR_HALF_WIDTH + TURN_HYSTERESIS) side = -1;
        else if (x <= targetX - CORRIDOR_HALF_WIDTH - TURN_HYSTERESIS) side = 1;
        if (!bounds.contains(x + side * .1f, y)) side = -side;
    }

    private float travelUntilContact(float travel, float dx, float dy, float distance, float vx, float vy) {
        // An oblique leg can miss the attack circle entirely.
        float along = dx * vx + dy * vy;
        float perpendicular2 = Math.max(0, distance * distance - along * along);
        float radius2 = attackRange * attackRange;
        if (along <= 0 || perpendicular2 > radius2) return travel;
        float contact = along - (float) Math.sqrt(radius2 - perpendicular2);
        return Math.min(travel, Math.max(0, contact));
    }

    private void walkWithinBounds(float mx, float my, ForestBounds bounds) {
        float fraction = bounds.allowedFraction(x, y, mx, my);
        movedX = mx * fraction;
        movedY = my * fraction;
        if (Math.abs(movedX) <= .001f) {
            movedX = movedY = 0;
            blocked = true;
            return;
        }
        x += movedX;
        y += movedY;
        left = movedX < 0;
    }
}
