package games.pixscape.enchantedforest;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Covered background rectangle and legal centers of a viewport inside it. */
final class ForestBounds {
    // Studio uses magnification; LibGDX camera.zoom multiplies the visible world size.
    static final float STUDIO_ZOOM = .7f;
    static final float CAMERA_ZOOM = 1f / STUDIO_ZOOM;
    final float minX, minY, maxX, maxY;

    ForestBounds(float minX, float minY, float maxX, float maxY) {
        if (!(maxX > minX && maxY > minY)) {
            throw new IllegalStateException("The forest background has no usable rectangular area");
        }
        this.minX = minX;
        this.minY = minY;
        this.maxX = maxX;
        this.maxY = maxY;
    }

    static ForestBounds fromTiles(List<Tile> tiles) {
        if (tiles.isEmpty()) throw new IllegalStateException("Missing background tiles: clairiere_ligne_*_colonne_*");
        Set<Integer> rows = new HashSet<Integer>();
        Set<Integer> columns = new HashSet<Integer>();
        Set<String> cells = new HashSet<String>();
        for (Tile tile : tiles) {
            rows.add(tile.row);
            columns.add(tile.column);
            if (!cells.add(tile.row + ":" + tile.column)) {
                throw new IllegalStateException("Duplicate forest background tile");
            }
        }
        if (tiles.size() != rows.size() * columns.size()) {
            throw new IllegalStateException("The forest background tile grid is incomplete");
        }
        float left = -Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
        float right = Float.MAX_VALUE, top = Float.MAX_VALUE;
        // Intersect row widths and column heights: a union would expose empty strips
        // along the authored rows, which are offset by a few world units.
        for (int row : rows) {
            float rowMin = Float.MAX_VALUE, rowMax = -Float.MAX_VALUE;
            for (Tile tile : tiles) if (tile.row == row) {
                rowMin = Math.min(rowMin, tile.bounds.minX);
                rowMax = Math.max(rowMax, tile.bounds.maxX);
            }
            left = Math.max(left, rowMin);
            right = Math.min(right, rowMax);
        }
        for (int column : columns) {
            float colMin = Float.MAX_VALUE, colMax = -Float.MAX_VALUE;
            for (Tile tile : tiles) if (tile.column == column) {
                colMin = Math.min(colMin, tile.bounds.minY);
                colMax = Math.max(colMax, tile.bounds.maxY);
            }
            bottom = Math.max(bottom, colMin);
            top = Math.min(top, colMax);
        }
        return new ForestBounds(left, bottom, right, top);
    }

    float zoomFor(float viewportWidth, float viewportHeight) {
        // Very wide/tall windows must not reveal outside the background.
        float maximum = Math.min((maxX - minX) / viewportWidth, (maxY - minY) / viewportHeight);
        return Math.min(CAMERA_ZOOM, maximum);
    }

    float clampX(float x, float visibleWidth) { return clampCenter(x, minX, maxX, visibleWidth); }
    float clampY(float y, float visibleHeight) { return clampCenter(y, minY, maxY, visibleHeight); }

    private static float clampCenter(float value, float min, float max, float visibleSize) {
        if (visibleSize >= max - min) return (min + max) * .5f;
        float half = visibleSize * .5f;
        return Math.max(min + half, Math.min(max - half, value));
    }

    static final class Tile {
        final int row, column;
        final ForestBounds bounds;
        Tile(int row, int column, ForestBounds bounds) {
            this.row = row;
            this.column = column;
            this.bounds = bounds;
        }
    }
}
