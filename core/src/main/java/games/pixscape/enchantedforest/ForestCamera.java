package games.pixscape.enchantedforest;

import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.math.Vector2;

/** Keeps the mage centered while constraining the whole view to the ground layer. */
final class ForestCamera {
    private final OrthographicCamera camera;
    private final MagePose mage;
    private final Vector2 center = new Vector2();
    final ForestBounds bounds;
    private ForestBounds centers;
    private float visibleWidth, visibleHeight;

    ForestCamera(ForestBounds bounds, OrthographicCamera camera, MagePose mage) {
        this.bounds = bounds;
        this.camera = camera;
        this.mage = mage;
        resize();
    }

    void resize() {
        if (camera.viewportWidth <= 0 || camera.viewportHeight <= 0) return;
        camera.zoom = bounds.zoomFor(camera.viewportWidth, camera.viewportHeight);
        float width = camera.viewportWidth * camera.zoom;
        float height = camera.viewportHeight * camera.zoom;
        if (width != visibleWidth || height != visibleHeight) {
            centers = bounds.inset(width * .5f, height * .5f);
            visibleWidth = width;
            visibleHeight = height;
        }
        follow();
    }

    void follow() {
        if (centers == null) return;
        centers.clamp(mage.x(), mage.y(), center);
        if (center.x != mage.x() || center.y != mage.y()) mage.setPosition(center.x, center.y);
        camera.position.set(mage.x(), mage.y(), 0);
        camera.update();
    }
}
