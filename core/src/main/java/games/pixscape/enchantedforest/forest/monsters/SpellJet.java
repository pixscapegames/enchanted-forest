package games.pixscape.enchantedforest.forest.monsters;

/** A swept envelope of the dense cyan jet, not a collision for each visual spark.
 * Births span emissionSeconds; particles decelerate along the authored linear velocity curve.
 * Body tests use sprite/world coordinates (hand height), never ground-circle distance.
 */
final class SpellJet {
    static final float HALF_WIDTH = 32; // Deliberately simple 64-pixel gameplay band.
    long id;
    float x, y, sign, speed, life, emissionSeconds, endSpeed, halfLength;
    float age, previousAge;
    boolean consumed;
    void reset(long id, float x, float y, boolean left, float speed, float life, float emissionSeconds,
             float endSpeed, float halfLength) {
        age = 0;
        previousAge = 0;
        consumed = false;
        this.id = id; this.x = x; this.y = y; sign = left ? -1 : 1;
        this.speed = speed; this.life = life; this.emissionSeconds = emissionSeconds;
        this.endSpeed = endSpeed; this.halfLength = halfLength;
    }
    float distance(float t) {
        t = Math.max(0, Math.min(life, t));
        return speed * (t + (endSpeed - 1) * t * t / (2 * life));
    }
    void advance(float dt) { previousAge = age; age += Math.max(0, dt); }
    boolean expired() { return age >= life + emissionSeconds; }
    boolean hit(float minX, float minY, float maxX, float maxY) {
        if (consumed || previousAge >= life + emissionSeconds) return false;
        float front = distance(Math.min(age, life));
        float tail = distance(Math.max(0, previousAge - emissionSeconds));
        float a = x + sign * tail, b = x + sign * front;
        boolean overlaps = Math.max(a, b) + halfLength >= minX && Math.min(a, b) - halfLength <= maxX
            && y + HALF_WIDTH >= minY && y - HALF_WIDTH <= maxY;
        if (overlaps) consumed = true;
        return overlaps;
    }
}
