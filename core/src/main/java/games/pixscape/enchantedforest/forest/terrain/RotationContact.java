package games.pixscape.enchantedforest.forest.terrain;

/** Swept ground-space circles: contact stays reliable when a frame covers a long move. */
public final class RotationContact {
    public static boolean touches(float startX, float startY, float endX, float endY, float radius) {
        float dx = endX - startX, dy = endY - startY;
        float length2 = dx * dx + dy * dy;
        float t = length2 > .0001f ? -(startX * dx + startY * dy) / length2 : 0;
        t = Math.max(0, Math.min(1, t));
        float x = startX + dx * t, y = startY + dy * t;
        return x * x + y * y <= radius * radius;
    }
}
