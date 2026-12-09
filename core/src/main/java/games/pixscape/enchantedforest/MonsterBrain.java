package games.pixscape.enchantedforest;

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
    static final float HIT_RECOIL = 45, HIT_RECOIL_SECONDS = .18f;
    enum State { WAITING, APPEARING, CHASE, IDLE, ANGER, ATTACK, HURT, DEAD, DISAPPEARING, DONE }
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
    private boolean attackDelivered;
    int health = MAX_HEALTH;
    private float recoilX, recoilY;
    private int side = 1;
    int revision;

    MonsterBrain(float appears, float attack, float attack2, float hurt, float disappears, float idle, float anger, float attackRange) {
        this(appears, new float[]{attack, attack2}, hurt, 0, disappears, idle, anger, attackRange);
    }
    MonsterBrain(float appears, float[] attacks, float hurt, float death, float disappears, float idle, float anger, float attackRange) {
        this.attacks = new float[attacks.length];
        System.arraycopy(attacks, 0, this.attacks, 0, attacks.length);
        this.appears = appears; this.hurt = hurt; this.death = death; this.disappears = disappears;
        this.idle = idle; this.anger = anger;
        this.attackRange = attackRange;
    }
    void spawn(float x, float y, float targetX) {
        if (state != State.WAITING) return;
        this.x = x; this.y = y;
        side = targetX < x ? -1 : 1;
        left = side < 0;
        enter(State.APPEARING);
    }
    boolean spawnDue() { return state == State.WAITING && wait >= SPAWN_DELAY && retry <= 0; }
    void deferSpawn() { retry = RETRY_SECONDS; }
    boolean touchable() { return state == State.CHASE || state == State.ATTACK || state == State.IDLE || state == State.ANGER; }
    boolean hit() { return hit(0, 0); }
    boolean hit(float awayX, float awayY) {
        if (!touchable()) return false;
        health--;
        float length = (float) Math.sqrt(awayX * awayX + awayY * awayY);
        recoilX = length > .001f ? awayX / length : 0;
        recoilY = length > .001f ? awayY / length : 0;
        attackImpact = false;
        zigzag = false;
        enter(State.HURT);
        return true;
    }
    void cancel() { enter(State.DONE); }
    private void enter(State next) { state = next; elapsed = 0; revision++; }

    void update(float dt, float targetX, float targetY, ForestBounds bounds) {
        update(dt, targetX, targetY, bounds, false);
    }
    void update(float dt, float targetX, float targetY, ForestBounds bounds, boolean heldByMagic) {
        movedX = movedY = 0;
        attackImpact = false;
        blocked = false;
        if (dt <= 0 || state == State.DONE) return;
        if (state == State.WAITING) { wait += dt; retry -= dt; return; }
        elapsed += dt;
        // At most one animation transition per update: hurt/disappear each get a visible start
        // and their full authored duration, even after a stalled render frame.
        float dx = targetX - x, dy = targetY - y;
        float distance = (float) Math.sqrt(dx * dx + dy * dy);
        if (state == State.APPEARING) {
            if (elapsed >= appears) enter(heldByMagic || distance > PURSUIT_DISTANCE ? State.IDLE : State.CHASE);
            return;
        }
        if (state == State.HURT) {
            float before = recoilProgress(elapsed - dt), after = recoilProgress(elapsed);
            float mx = recoilX * HIT_RECOIL * (after - before), my = recoilY * HIT_RECOIL * (after - before);
            float fraction = allowedFraction(mx, my, bounds);
            x += mx * fraction; y += my * fraction;
            if (elapsed >= hurt) enter(health == 0 ? (death > 0 ? State.DEAD : State.DISAPPEARING)
                : heldByMagic || Math.hypot(targetX - x, targetY - y) > PURSUIT_DISTANCE ? State.IDLE : State.CHASE);
            return;
        }
        if (state == State.DEAD) { if (elapsed >= death) enter(State.DISAPPEARING); return; }
        if (state == State.DISAPPEARING) { if (elapsed >= disappears) enter(State.DONE); return; }
        if (heldByMagic || distance > PURSUIT_DISTANCE) {
            if (state == State.IDLE) {
                if (elapsed >= idle * IDLE_REPETITIONS) enter(State.ANGER);
            } else if (state == State.ANGER) {
                if (elapsed >= anger) enter(State.IDLE);
            } else {
                zigzag = false;
                enter(State.IDLE);
            }
            return;
        }
        if (state == State.IDLE || state == State.ANGER) { enter(State.CHASE); return; }
        if (state == State.ATTACK) {
            float attack = attacks[attackVariant];
            // Strike on the middle frame, once per swing. Moving away can dodge it.
            if (!attackDelivered && elapsed >= attack * .5f) {
                attackDelivered = true;
                attackImpact = distance <= attackRange + ATTACK_EXIT_MARGIN
                    && (left ? dx <= 5 : dx >= -5);
            }
            if (elapsed >= attack + attackDelay) {
                if (distance > attackRange + ATTACK_EXIT_MARGIN) enter(State.CHASE);
                else beginAttack(dx);
            }
            return;
        }
        if (distance <= attackRange + .01f) { beginAttack(dx); return; }
        if (zigzag && Math.abs(dy) < MAX_SLOPE * Math.abs(dx) * .85f) zigzag = false;
        if (!zigzag && Math.abs(dy) > MAX_SLOPE * Math.abs(dx)) {
            zigzag = true;
            side = Math.abs(dx) > TURN_HYSTERESIS ? (dx < 0 ? -1 : 1)
                : bounds.maxX - x >= x - bounds.minX ? 1 : -1;
        }
        float vx, vy;
        if (zigzag) {
            if (x >= targetX + CORRIDOR_HALF_WIDTH + TURN_HYSTERESIS) side = -1;
            else if (x <= targetX - CORRIDOR_HALF_WIDTH - TURN_HYSTERESIS) side = 1;
            if (side > 0 && x >= bounds.maxX - .1f) side = -1;
            else if (side < 0 && x <= bounds.minX + .1f) side = 1;
            vx = side;
            vy = Math.signum(dy) * MAX_SLOPE;
        } else {
            vx = dx / distance; vy = dy / distance;
            side = vx < 0 ? -1 : 1;
        }
        float norm = (float) Math.sqrt(vx * vx + vy * vy);
        vx /= norm; vy /= norm;
        float travel = SPEED * dt;
        // Stop at the first contact with attack range only if this actual heading intersects
        // it. Oblique zigzag legs otherwise retain full speed, including corridor crossings.
        // Keep one heading per update; averaging a turn could create a net vertical movement.
        float along = dx * vx + dy * vy;
        float perpendicular2 = Math.max(0, distance * distance - along * along);
        if (along > 0 && perpendicular2 <= attackRange * attackRange) {
            float contact = along - (float) Math.sqrt(attackRange * attackRange - perpendicular2);
            travel = Math.min(travel, Math.max(0, contact));
        }
        float mx = vx * travel, my = vy * travel;
        float fraction = allowedFraction(mx, my, bounds);
        movedX = mx * fraction; movedY = my * fraction;
        if (Math.abs(movedX) > .001f) {
            x += movedX; y += movedY; left = movedX < 0;
        } else { movedX = movedY = 0; blocked = true; }
    }
    private float allowedFraction(float mx, float my, ForestBounds bounds) {
        float fraction = 1;
        if (mx > 0) fraction = Math.min(fraction, (bounds.maxX - x) / mx);
        if (mx < 0) fraction = Math.min(fraction, (bounds.minX - x) / mx);
        if (my > 0) fraction = Math.min(fraction, (bounds.maxY - y) / my);
        if (my < 0) fraction = Math.min(fraction, (bounds.minY - y) / my);
        return Math.max(0, fraction);
    }
    private float recoilProgress(float time) {
        float t = Math.max(0, Math.min(1, time / HIT_RECOIL_SECONDS));
        return t * (2 - t);
    }
    private void beginAttack(float dx) {
        // Draw once per swing, keeping the animation and recovery stable across frames.
        attackVariant = attackRandom.nextInt(attacks.length);
        attackDelay = MIN_ATTACK_DELAY + attackRandom.nextFloat() * (MAX_ATTACK_DELAY - MIN_ATTACK_DELAY);
        attackDelivered = false;
        if (Math.abs(dx) > 5) left = dx < 0;
        enter(State.ATTACK);
    }
}
