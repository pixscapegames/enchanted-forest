package games.pixscape.enchantedforest;

/** Active-time hurt and short, decelerating knockback, independent of render frame rate. */
final class MageHit {
    static final float DISTANCE = 80, RECOIL_SECONDS = .22f;
    private final float duration;
    private float directionX, directionY;
    float elapsed, dx, dy;
    boolean active;

    MageHit(float duration) { this.duration = duration; }
    boolean start(float awayX, float awayY) {
        if (active) return false;
        float length = (float) Math.hypot(awayX, awayY);
        directionX = length > .001f ? awayX / length : 1;
        directionY = length > .001f ? awayY / length : 0;
        active = true; elapsed = dx = dy = 0;
        return true;
    }
    void update(float dt) {
        dx = dy = 0;
        if (!active || dt <= 0) return;
        float before = progress(elapsed);
        elapsed += dt;
        float distance = DISTANCE * (progress(elapsed) - before);
        dx = directionX * distance; dy = directionY * distance;
        if (elapsed >= duration) active = false;
    }
    private float progress(float time) {
        float t = Math.min(1, time / Math.min(RECOIL_SECONDS, duration));
        return t * (2 - t);
    }
    void cancel() { active = false; dx = dy = 0; }
}
