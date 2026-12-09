package games.pixscape.enchantedforest;

import com.artemis.Aspect;
import com.artemis.World;
import com.artemis.utils.IntBag;
import com.badlogic.gdx.graphics.OrthographicCamera;
import games.pixscape.runtime.api.TransformFacade;
import games.pixscape.runtime.component.AABBComponent;
import games.pixscape.runtime.component.PixscapeIdentityComponent;
import games.pixscape.runtime.engine.PixscapeEngine;
import java.util.ArrayList;
import java.util.List;

/** Keeps the mage centered while constraining both actor and view to the authored background. */
final class ForestCamera {
    private static final String TILE_PREFIX = "clairiere_ligne_";
    private final OrthographicCamera camera;
    private final TransformFacade mage;
    final ForestBounds bounds;

    ForestCamera(PixscapeEngine engine, OrthographicCamera camera, TransformFacade mage) {
        this.camera = camera;
        this.mage = mage;
        World world = engine.api().ecs().world();
        IntBag entities = world.getAspectSubscriptionManager()
            .get(Aspect.all(PixscapeIdentityComponent.class, AABBComponent.class)).getEntities();
        List<ForestBounds.Tile> tiles = new ArrayList<ForestBounds.Tile>();
        for (int i = 0; i < entities.size(); i++) {
            int entity = entities.get(i);
            String name = world.getMapper(PixscapeIdentityComponent.class).get(entity).name;
            if (name == null || !name.startsWith(TILE_PREFIX)) continue;
            int separator = name.indexOf("_colonne_", TILE_PREFIX.length());
            if (separator < 0) throw new IllegalStateException("Invalid forest background tile name: " + name);
            int row = Integer.parseInt(name.substring(TILE_PREFIX.length(), separator));
            int column = Integer.parseInt(name.substring(separator + "_colonne_".length()));
            // Scene READY has already resolved world geometry; never derive limits from atlas pixels.
            AABBComponent box = world.getMapper(AABBComponent.class).get(entity);
            tiles.add(new ForestBounds.Tile(row, column,
                new ForestBounds(box.minX, box.minY, box.maxX, box.maxY)));
        }
        bounds = ForestBounds.fromTiles(tiles);
        resize();
    }

    void resize() {
        if (camera.viewportWidth <= 0 || camera.viewportHeight <= 0) return;
        camera.zoom = bounds.zoomFor(camera.viewportWidth, camera.viewportHeight);
        follow();
    }

    void follow() {
        float x = bounds.clampX(mage.x(), camera.viewportWidth * camera.zoom);
        float y = bounds.clampY(mage.y(), camera.viewportHeight * camera.zoom);
        if (x != mage.x() || y != mage.y()) mage.setPosition(x, y);
        camera.position.set(x, y, 0);
        camera.update();
    }
}
