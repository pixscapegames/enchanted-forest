package games.pixscape.enchantedforest.forest.monsters;

/** Rigid visual rotation around the ground contact; authored transforms/footprint stay intact. */
final class MonsterTilt {
    static final float DIRECTION_FACTOR = 1f / 3f;
    static final float MAX_DEGREES = 30 * DIRECTION_FACTOR, DEGREES_PER_SECOND = 120;
    final float[] offsets = new float[8];
    private final float[] corners, original;
    private final float pivotX, pivotY, scaleX, scaleY;
    float degrees;
    MonsterTilt(float width, float height, float pivotX, float pivotY, float scaleX, float scaleY, float[] authored) {
        this.pivotX = pivotX; this.pivotY = pivotY; this.scaleX = scaleX; this.scaleY = scaleY;
        original = new float[]{0, 0, width, 0, width, height, 0, height};
        corners = new float[8];
        for (int i = 0; i < 8; i++) { offsets[i] = authored[i]; corners[i] = original[i] + authored[i]; }
    }
    boolean update(float dx, float dy, float dt, boolean frozen) {
        if (frozen || dt <= 0) return false;
        float target = Math.abs(dx) <= .0001f ? 0
            : (float) Math.toDegrees(Math.atan2(dy, Math.abs(dx))) * (dx < 0 ? -1 : 1) * DIRECTION_FACTOR;
        target = Math.max(-MAX_DEGREES, Math.min(MAX_DEGREES, target));
        float step = DEGREES_PER_SECOND * dt;
        float next = degrees + Math.max(-step, Math.min(step, target - degrees));
        if (next == degrees) return false;
        degrees = next;
        float c = (float) Math.cos(Math.toRadians(degrees)), s = (float) Math.sin(Math.toRadians(degrees));
        for (int i = 0; i < 8; i += 2) {
            float x = (corners[i] - pivotX) * scaleX, y = (corners[i + 1] - pivotY) * scaleY;
            offsets[i] = pivotX + (x * c - y * s) / scaleX - original[i];
            offsets[i + 1] = pivotY + (x * s + y * c) / scaleY - original[i + 1];
        }
        return true;
    }
}
