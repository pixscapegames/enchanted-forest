package games.pixscape.enchantedforest.forest.view;

import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.math.Vector2;
import games.pixscape.enchantedforest.forest.mage.MagePose;
import games.pixscape.enchantedforest.forest.terrain.ForestBounds;

/** Follows the mage's visual anchor as far as the ground layer allows. */
public final class ForestCamera {
    private final OrthographicCamera camera;
    private final MagePose mage;
    private final Vector2 center = new Vector2();
    private final ForestBounds bounds;
    private ForestBounds centers;
    private float visibleWidth, visibleHeight;

    public ForestCamera(ForestBounds bounds, OrthographicCamera camera, MagePose mage) {
        this.bounds = bounds;
        this.camera = camera;
        this.mage = mage;
        resize();
    }

    public void resize() {
        if (camera.viewportWidth <= 0 || camera.viewportHeight <= 0) return;
        camera.zoom = bounds.zoomFor(camera.viewportWidth, camera.viewportHeight);
        follow();
    }

    public void follow() {
        float width = camera.viewportWidth * camera.zoom;
        float height = camera.viewportHeight * camera.zoom;
        if (width <= 0 || height <= 0) return;
        if (width != visibleWidth || height != visibleHeight) {
            centers = bounds.inset(width * .5f, height * .5f);
            visibleWidth = width;
            visibleHeight = height;
        }
        centers.clamp(mage.x(), mage.y(), center);
        camera.position.set(center.x, center.y, 0);
        camera.update();
    }
}
