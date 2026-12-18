package games.pixscape.enchantedforest;

import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.math.Vector2;
import games.pixscape.runtime.api.TiledLayerFacade;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.tiled.TiledProjection;

/** Keeps the mage centered while constraining the whole view to the ground layer. */
final class ForestCamera {
    private final OrthographicCamera camera;
    private final MagePose mage;
    private final Vector2 center = new Vector2();
    final ForestBounds bounds;
    private ForestBounds centers;

    ForestCamera(PixscapeEngine engine, OrthographicCamera camera, MagePose mage) {
        this.camera = camera;
        this.mage = mage;
        int ground = engine.api().entities().requireName("Sol").entityId();
        TiledLayerFacade layer = engine.api().tiled().requireEntityId(ground).layer();
        if (layer.projection() != TiledProjection.ORTHO) {
            throw new IllegalStateException("Expected an orthogonal forest ground layer");
        }
        float x = layer.tileToWorldX(0, 0), y = layer.tileToWorldY(0, 0);
        bounds = new ForestBounds(x, y, x + layer.width() * layer.tileWidth(), y + layer.height() * layer.tileHeight());
        resize();
    }

    void resize() {
        if (camera.viewportWidth <= 0 || camera.viewportHeight <= 0) return;
        camera.zoom = bounds.zoomFor(camera.viewportWidth, camera.viewportHeight);
        centers = bounds.inset(camera.viewportWidth * camera.zoom * .5f, camera.viewportHeight * camera.zoom * .5f);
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
