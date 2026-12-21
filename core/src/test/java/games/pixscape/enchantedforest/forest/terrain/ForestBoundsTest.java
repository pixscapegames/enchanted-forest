package games.pixscape.enchantedforest.forest.terrain;

import com.badlogic.gdx.math.Vector2;

/** Camera and actor checks without a renderer. */
public final class ForestBoundsTest {
    private static int assertions;

    public static void main(String[] args) {
        checkSmallGround();
        ForestBounds map = ForestBounds.isometric(128, 0, 50, 50, 256, 128);
        close(map.zoomFor(1280, 720), 1f / .7f, "Studio 70 percent magnification");
        close(map.zoomFor(1920, 1080), 1f / .7f, "resize retains Studio magnification");
        check(!map.contains(map.minX, map.minY), "envelope corner is outside the ground");
        check(map.contains(128, 0) && map.contains(6528, 3200), "ground includes the tips");
        close(map.allowedFraction(128, 3200, 6400, 3200), .5f, "actor stops at sloping edge");
        close(map.allowedFraction(3328, 4800, -40, 0), 1, "actor can move back inside");
        close(map.allowedFraction(3328, 4800, 40, 0), 0, "outward recoil stops at edge");

        Vector2 center = new Vector2();
        for (int[] viewport : new int[][]{{1280, 720}, {1920, 1080}, {2560, 1080}, {3840, 2160},
                {720, 1280}, {320, 2000}, {10000, 200}, {200, 10000}}) {
            float zoom = map.zoomFor(viewport[0], viewport[1]);
            float hw = viewport[0] * zoom / 2, hh = viewport[1] * zoom / 2;
            ForestBounds centers = map.inset(hw, hh);
            check(zoom > 0 && centers.maxX > centers.minX && centers.maxY > centers.minY, "travel remains possible");
            for (float x : new float[]{-10000, 128, 1100, 10000}) {
                for (float y : new float[]{-10000, 3200, 4050, 10000}) {
                    centers.clamp(x, y, center);
                    for (int i : new int[]{-1, 1}) for (int j : new int[]{-1, 1}) {
                        float dx = center.x + i * hw - 128, dy = center.y + j * hh - 3200;
                        check(Math.abs(dx) / 2 + Math.abs(dy) <= 3200.001f, "viewport corner inside diamond");
                    }
                    float cx = center.x, cy = center.y;
                    centers.clamp(cx, cy, center);
                    close(center.x, cx, "stable horizontal position at rest");
                    close(center.y, cy, "stable vertical position at rest");
                }
            }
        }

        // A non-square grid with a translated origin and a different tile aspect ratio.
        ForestBounds offset = ForestBounds.isometric(-300, 100, 8, 4, 120, 40);
        ForestBounds centers = offset.inset(60, 20);
        centers.clamp(-180, 220, center);
        close(center.x, -180, "interior x unchanged");
        close(center.y, 220, "interior y unchanged");
        for (int u : new int[]{1, 7}) for (int v : new int[]{1, 3}) {
            float x = -300 + (u - v) * 60, y = 100 + (u + v) * 20;
            centers.clamp(x, y, center);
            close(center.x, x, "offset grid corner x");
            close(center.y, y, "offset grid corner y");
            check(!centers.contains(x, y + (u == 1 ? -1 : 1)), "corner reaches an edge");
        }
        System.out.println("Forest camera bounds: " + assertions + " assertions passed");
    }

    private static void checkSmallGround() {
        ForestBounds ground = new ForestBounds(-80, 20, 120, 120);
        Vector2 center = new Vector2();
        ground.inset(150, 15).clamp(200, 200, center);
        check(center.epsilonEquals(20, 105, .001f), "wide view still follows vertically");
        ground.inset(25, 50).clamp(-100, 200, center);
        check(center.epsilonEquals(-55, 70, .001f), "exact height still follows horizontally");
        ground.inset(150, 90).clamp(-100, -100, center);
        check(center.epsilonEquals(20, 70, .001f), "oversized view stays centered");

        ForestBounds diamond = ForestBounds.isometric(50, -20, 4, 4, 100, 50);
        diamond.inset(200, 150).clamp(900, 600, center);
        check(center.epsilonEquals(50, 80, .001f), "collapsed diamond stays centered");
        ForestBounds feet = diamond.insetCircle(10);
        feet.clamp(150, 160, center);
        close((center.x - 50) * .5f + center.y - 80, 100 - 10 * (float) Math.sqrt(1.25),
            "circular footprint respects the sloping edge");
    }

    private static void close(float actual, float expected, String message) {
        check(Math.abs(actual - expected) < .001f, message);
    }
    private static void check(boolean value, String message) {
        assertions++;
        if (!value) throw new AssertionError(message);
    }

    public static ForestBounds flightDiamond() {
        return ForestBounds.isometric(130, -120, 11, 42, 64, 32);
    }
}
