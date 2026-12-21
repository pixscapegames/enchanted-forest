package games.pixscape.enchantedforest.forest.terrain;

import com.badlogic.gdx.math.Intersector;
import com.badlogic.gdx.math.Vector2;
import games.pixscape.runtime.api.TiledLayerFacade;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.tiled.TiledProjection;

/** World rectangle or projected isometric grid, with its axis-aligned envelope. */
public final class ForestBounds {
    static final float CAMERA_ZOOM = 1f / .7f;
    final float minX, minY, maxX, maxY;
    private final float cx, cy, slope, halfU, halfV;
    private final double normalLength;
    private final float[] corners;

    public static ForestBounds fromGround(PixscapeEngine engine) {
        int ground = engine.api().entities().requireName("Sol").entityId();
        TiledLayerFacade layer = engine.api().tiled().requireEntityId(ground).layer();
        if (layer.projection() != TiledProjection.ORTHO) {
            throw new IllegalStateException("Expected an orthogonal forest ground layer");
        }
        float x = layer.tileToWorldX(0, 0), y = layer.tileToWorldY(0, 0);
        return new ForestBounds(x, y, x + layer.width() * layer.tileWidth(), y + layer.height() * layer.tileHeight());
    }

    public ForestBounds(float minX, float minY, float maxX, float maxY) {
        this((minX + maxX) * .5f, (minY + maxY) * .5f, 0, (maxX - minX) * .5f, (maxY - minY) * .5f);
    }

    static ForestBounds isometric(float startX, float startY, int columns, int rows, float tileWidth, float tileHeight) {
        float cx = startX + (columns - rows) * tileWidth * .25f;
        float cy = startY + (columns + rows) * tileHeight * .25f;
        return new ForestBounds(cx, cy, tileHeight / tileWidth, columns * tileHeight * .5f, rows * tileHeight * .5f);
    }

    // Relative to the center, the two pairs of sloping edges are at
    // y + slope*x = +/-halfU and y - slope*x = +/-halfV. Each tile adds one tileHeight.
    private ForestBounds(float cx, float cy, float slope, float halfU, float halfV) {
        if (!(halfU >= 0 && halfV >= 0)) throw new IllegalStateException("Invalid forest bounds");
        this.cx = cx;
        this.cy = cy;
        this.slope = slope;
        // Grid edges have normals (+/-slope, 1), or unit normals for a rectangle.
        normalLength = Math.sqrt(1 + slope * slope);
        this.halfU = halfU;
        this.halfV = halfV;
        float halfWidth = slope == 0 ? halfU : (halfU + halfV) / (2 * slope);
        float halfHeight = slope == 0 ? halfV : (halfU + halfV) * .5f;
        minX = cx - halfWidth;
        maxX = cx + halfWidth;
        minY = cy - halfHeight;
        maxY = cy + halfHeight;
        if (slope == 0) {
            corners = null;
        } else {
            float offset = (halfU - halfV) * .5f;
            corners = new float[] {cx - offset / slope, minY, maxX, cy + offset,
                cx + offset / slope, maxY, minX, cy - offset};
        }
    }

    public float zoomFor(float viewportWidth, float viewportHeight) {
        float maximum = slope == 0 ? Math.min(2 * halfU / viewportWidth, 2 * halfV / viewportHeight)
            : 2 * Math.min(halfU, halfV) / (viewportHeight + slope * viewportWidth);
        // Keep some travel even when a very large window could show the entire playable span.
        return Math.min(CAMERA_ZOOM, .9f * maximum);
    }

    public ForestBounds inset(float halfWidth, float halfHeight) {
        // A projected corner contributes both offsets along each grid axis.
        float marginU = slope == 0 ? halfWidth : halfHeight + slope * halfWidth;
        float marginV = slope == 0 ? halfHeight : marginU;
        // Center the view on any axis it completely covers.
        return new ForestBounds(cx, cy, slope, Math.max(0, halfU - marginU), Math.max(0, halfV - marginV));
    }

    public ForestBounds insetCircle(float radius) {
        float margin = (float) (radius * normalLength);
        if (margin >= Math.min(halfU, halfV)) {
            throw new IllegalStateException("No room to move a circle of radius " + radius + " inside the forest");
        }
        return new ForestBounds(cx, cy, slope, halfU - margin, halfV - margin);
    }

    public boolean contains(double x, double y) {
        if (slope == 0) return x >= minX && x <= maxX && y >= minY && y <= maxY;
        double dx = (x - cx) * slope, dy = y - cy;
        return Math.abs(dy + dx) <= halfU && Math.abs(dy - dx) <= halfV;
    }

    public void clamp(float x, float y, Vector2 out) {
        if (contains(x, y)) {
            out.set(x, y);
            return;
        }
        if (slope == 0) {
            out.set(Math.max(minX, Math.min(maxX, x)), Math.max(minY, Math.min(maxY, y)));
            return;
        }
        // Project onto the nearest edge in world space so movement slides along the slope.
        float bestX = 0, bestY = 0, bestDistance = Float.MAX_VALUE;
        for (int i = 0; i < corners.length; i += 2) {
            int j = (i + 2) % corners.length;
            Intersector.nearestSegmentPoint(corners[i], corners[i + 1], corners[j], corners[j + 1], x, y, out);
            float distance = out.dst2(x, y);
            if (distance < bestDistance) {
                bestX = out.x;
                bestY = out.y;
                bestDistance = distance;
            }
        }
        out.set(bestX, bestY);
    }

    // Redirect only the components that would cross an edge, in the grid's own axes.
    public void fitDisplacement(double x, double y, double dx, double dy, double reach, Vector2 out) {
        x -= cx;
        y -= cy;
        if (slope == 0) {
            out.set(fitAxis(x, dx, halfU, reach), fitAxis(y, dy, halfV, reach));
            return;
        }
        reach *= normalLength;
        float u = fitAxis(y + slope * x, dy + slope * dx, halfU, reach);
        float v = fitAxis(y - slope * x, dy - slope * dx, halfV, reach);
        out.set((u - v) / (2 * slope), (u + v) * .5f);
    }

    private static float fitAxis(double position, double step, float halfSpan, double reach) {
        if (Math.abs(position + step) <= halfSpan) return (float) step;
        // Scale the range to the roomier half instead of always landing on its edge.
        if (position * step > 0) step = -step;
        return (float) (step * Math.min(1, halfSpan / reach));
    }

    public float allowedFraction(float x, float y, float dx, float dy) {
        x -= cx;
        y -= cy;
        if (slope == 0) return Math.min(fraction(x, dx, halfU), fraction(y, dy, halfV));
        return Math.min(fraction(y + slope * x, dy + slope * dx, halfU),
            fraction(y - slope * x, dy - slope * dx, halfV));
    }

    private static float fraction(float value, float delta, float limit) {
        if (delta == 0) return 1;
        float edge = delta > 0 ? limit : -limit;
        return Math.max(0, Math.min(1, (edge - value) / delta));
    }

    public float minX() { return minX; }
    public float minY() { return minY; }
    public float maxX() { return maxX; }
    public float maxY() { return maxY; }

    public static float cameraZoom() { return CAMERA_ZOOM; }
}
