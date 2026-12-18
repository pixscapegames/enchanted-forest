package games.pixscape.enchantedforest;

import com.badlogic.gdx.math.Vector2;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.api.TransformFacade;

/** World pose of the animated member. Only its Game Object moves during play. */
final class MagePose {
    private final TransformFacade root, member;
    private final Vector2 offset, footOffset;
    final float footRadius;

    MagePose(EntityRef actor) {
        EntityRef parent = actor.parent();
        if (parent == null || parent.parent() != null)
            throw new IllegalStateException("Expected 'mage' inside a top-level Game Object");
        root = parent.transform();
        member = actor.transform();
        // The root only translates. Keep the authored offset so movement is visible to
        // gameplay immediately, before the next engine update publishes world transforms.
        offset = root.localVectorToWorld(member.x() - root.originX(), member.y() - root.originY(), new Vector2())
            .add(root.originX(), root.originY());
        if (!actor.spatial().hasOwnFootprint())
            throw new IllegalStateException("Mage needs its authored ground footprint");
        // Footprints are already measured in world pixels, independent of visual scale.
        footOffset = new Vector2(actor.spatial().footprintOffsetX(), actor.spatial().footprintOffsetY())
            .rotateRad(rotationRad());
        footRadius = actor.spatial().footprintRadius();
    }

    float x() { return root.x() + offset.x; }
    float y() { return root.y() + offset.y; }
    float groundX() { return x() + footOffset.x; }
    float groundY() { return y() + footOffset.y; }
    float rotationRad() { return root.rotationRad() + member.rotationRad(); }
    float originX() { return member.originX(); }
    float originY() { return member.originY(); }
    float scaleX() { return root.scaleX() * member.scaleX(); }
    float scaleY() { return root.scaleY() * member.scaleY(); }
    void moveBy(float dx, float dy) { root.moveBy(dx, dy); }
    void setPosition(float x, float y) { root.setPosition(x - offset.x, y - offset.y); }
}
