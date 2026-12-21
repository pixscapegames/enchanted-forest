package games.pixscape.enchantedforest.forest.monsters;

import games.pixscape.enchantedforest.forest.terrain.ForestBounds;

import java.util.Random;

/** Bounded search in the intersection of full-sprite visibility and playable ground limits. */
final class MonsterSpawn {
    static final float MIN_WIDTH_FRACTION = .30f, SCREEN_MARGIN = 16;
    private final Random random = new Random();
    interface SiteFilter { boolean accepts(float x, float y); }
    float x, y;
    boolean find(ForestBounds allowed, float targetX, float targetY, float minimum) {
        return find(allowed, targetX, targetY, minimum, random.nextInt(4), null);
    }
    boolean find(ForestBounds allowed, float targetX, float targetY, float minimum, int preferredSide, SiteFilter filter) {
        // Prefer one of four shuffled sectors: right, above, left, below. Fall back only if blocked by bounds/spacing.
        for (int sector = 0; sector < 4; sector++) {
            int side = (preferredSide + sector) % 4;
            for (int i = 0; i < 64; i++) {
                double angle = (side + random.nextDouble() - .5) * Math.PI / 2;
                float distance = minimum * (1 + random.nextFloat() * .35f);
                float cx = targetX + (float) Math.cos(angle) * distance;
                float cy = targetY + (float) Math.sin(angle) * distance;
                if (valid(cx, cy, allowed, targetX, targetY, minimum, filter)) return true;
            }
            // Bounded deterministic fallback, including all corners.
            for (int iy = 0; iy <= 8; iy++) for (int ix = 0; ix <= 8; ix++) {
                float cx = allowed.minX() + (allowed.maxX() - allowed.minX()) * ix / 8;
                float cy = allowed.minY() + (allowed.maxY() - allowed.minY()) * iy / 8;
                if (sector(cx - targetX, cy - targetY) == side
                        && valid(cx, cy, allowed, targetX, targetY, minimum, filter)) return true;
            }
        }
        return false;
    }
    static int sector(float dx, float dy) {
        return Math.abs(dx) >= Math.abs(dy) ? (dx >= 0 ? 0 : 2) : (dy >= 0 ? 1 : 3);
    }
    private boolean valid(float cx, float cy, ForestBounds b, float tx, float ty, float minimum, SiteFilter filter) {
        if (cx < b.minX() || cx > b.maxX() || cy < b.minY() || cy > b.maxY()) return false;
        float dx = cx - tx, dy = cy - ty;
        if (dx * dx + dy * dy < minimum * minimum) return false;
        if (filter != null && !filter.accepts(cx, cy)) return false;
        x = cx; y = cy; return true;
    }
}
