package games.pixscape.enchantedforest;

import java.util.ArrayList;
import java.util.List;

/** Dependency-free camera boundary checks. */
public final class ForestBoundsTest {
    private static int assertions;

    public static void main(String[] args) {
        ForestBounds bounds = new ForestBounds(-2000, -1500, 2000, 1500);
        close(bounds.zoomFor(1280, 720), 1f / .7f, "Studio 70 percent magnification");
        close(bounds.zoomFor(1920, 1080), 1f / .7f, "resize retains Studio magnification");
        close(bounds.clampX(10000, 1280), 1360, "right edge includes half viewport");
        close(bounds.clampX(-10000, 1280), -1360, "left edge includes half viewport");
        close(bounds.clampY(10000, 720), 1140, "top edge includes half viewport");
        close(bounds.clampY(-10000, 720), -1140, "bottom edge includes half viewport");
        close(bounds.clampX(54, 1280), 54, "interior motion unchanged");
        close(bounds.clampX(10000, 2400), 800, "wider viewport reduces travel");
        close(bounds.clampX(10000, 4000), 0, "full-width view locks center");
        close(bounds.clampY(10000, 5000), 0, "oversized view stays centered");
        ForestBounds offset = new ForestBounds(-100, 200, 1900, 1200);
        close(offset.clampX(10000, 2000), 900, "non-origin background center");

        for (int[] viewport : new int[][]{{1280, 720}, {1920, 1080}, {2560, 1080},
                {720, 1280}, {320, 2000}, {10000, 200}, {200, 10000}}) {
            float zoom = bounds.zoomFor(viewport[0], viewport[1]);
            float width = viewport[0] * zoom, height = viewport[1] * zoom;
            check(zoom > 0 && width <= 4000.001f && height <= 3000.001f, "viewport fits background");
            for (float x : new float[]{-10000, 0, 10000}) {
                for (float y : new float[]{-10000, 0, 10000}) {
                    float cx = bounds.clampX(x, width), cy = bounds.clampY(y, height);
                    check(cx - width / 2 >= bounds.minX - .001f && cx + width / 2 <= bounds.maxX + .001f,
                        "both horizontal view edges covered");
                    check(cy - height / 2 >= bounds.minY - .001f && cy + height / 2 <= bounds.maxY + .001f,
                        "both vertical view edges covered");
                }
            }
        }
        List<ForestBounds.Tile> tiles = new ArrayList<ForestBounds.Tile>();
        tiles.add(tile(1, 1, 0, 100, 100, 200));
        tiles.add(tile(1, 2, 100, 100, 200, 200));
        tiles.add(tile(2, 1, -4, 0, 96, 100));
        tiles.add(tile(2, 2, 96, .5f, 196, 100.5f));
        ForestBounds safe = ForestBounds.fromTiles(tiles);
        close(safe.minX, 0, "offset rows use common left edge");
        close(safe.maxX, 196, "offset rows use common right edge");
        close(safe.minY, .5f, "offset columns use common bottom edge");
        close(safe.maxY, 200, "common top edge");
        tiles.remove(0);
        boolean failed = false;
        try { ForestBounds.fromTiles(tiles); } catch (IllegalStateException expected) { failed = true; }
        check(failed, "incomplete background gives a clear failure");
        System.out.println("Forest camera bounds: " + assertions + " assertions passed");
    }

    private static ForestBounds.Tile tile(int row, int column, float x1, float y1, float x2, float y2) {
        return new ForestBounds.Tile(row, column, new ForestBounds(x1, y1, x2, y2));
    }
    private static void close(float actual, float expected, String message) {
        check(Math.abs(actual - expected) < .001f, message);
    }
    private static void check(boolean value, String message) {
        assertions++;
        if (!value) throw new AssertionError(message);
    }
}
