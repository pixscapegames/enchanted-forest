package games.pixscape.enchantedforest.forest.mage;

import com.badlogic.gdx.math.Vector2;
import games.pixscape.enchantedforest.forest.terrain.ForestBounds;
import games.pixscape.runtime.api.ActionTarget;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.api.TransformFacade;

/** World pose of the animated member. Only its Game Object moves during play. */
public final class MagePose implements ActionTarget.Pose {
    private final EntityRef actor;
    private final TransformFacade root, member;
    private final Vector2 offset, ownerOffset, footOffset;
    private final ForestBounds footLimits;
    private final Vector2 feet = new Vector2();
    final int layer;
    final float footRadius;

    MagePose(EntityRef actor, ForestBounds terrain) {
        this.actor = actor;
        layer = actor.renderOrder().layerIndex();
        EntityRef parent = actor.parent();
        if (parent == null || parent.parent() != null)
            throw new IllegalStateException("Expected 'mage' inside a top-level Game Object");
        root = parent.transform();
        member = actor.transform();
        // The root only translates. Keep the authored offset so movement is visible to
        // gameplay immediately, before the next engine update publishes world transforms.
        offset = root.localVectorToWorld(member.x() - root.originX(), member.y() - root.originY(), new Vector2())
            .add(root.originX(), root.originY());
        EntityRef owner = actor.spatial().resolvedOwner();
        if (owner == null) {
            throw new IllegalStateException("Mage needs a ground footprint on the member or its root");
        }
        // World-pixel offsets rotate with the owner, independently of image scale.
        boolean inherited = owner.entityId() == parent.entityId();
        ownerOffset = inherited ? new Vector2() : offset;
        footOffset = new Vector2(owner.spatial().footprintOffsetX(), owner.spatial().footprintOffsetY())
            .rotateRad(inherited ? root.rotationRad() : rotationRad());
        footRadius = owner.spatial().footprintRadius();
        // Leave one world-coordinate ULP for rounding between feet, member and root.
        float precision = floatUlp(Math.max(terrain.maxX() - terrain.minX(), terrain.maxY() - terrain.minY()));
        footLimits = terrain.insetCircle(footRadius + precision);
        placeRoot(root.x(), root.y());
    }

    // GWT lacks Math.ulp(float). A normal float has 23 fraction bits, so its
    // spacing is 2^(exponent - 23), down to the shared spacing of subnormals.
    static float floatUlp(float value) {
        float powerOfTwo = Float.intBitsToFloat(Float.floatToIntBits(value) & 0x7f800000);
        return Math.max(Float.MIN_VALUE, powerOfTwo * 0x1.0p-23f);
    }

    @Override public boolean alive() { return actor.exists(); }
    @Override public float x() { return root.x() + offset.x; }
    @Override public float y() { return root.y() + offset.y; }
    public float groundX() { return groundX(root.x()); }
    public float groundY() { return groundY(root.y()); }
    @Override public float rotationRad() { return root.rotationRad() + member.rotationRad(); }
    @Override public float originX() { return member.originX(); }
    @Override public float originY() { return member.originY(); }
    public float scaleX() { return root.scaleX() * member.scaleX(); }
    public float scaleY() { return root.scaleY() * member.scaleY(); }

    void moveBy(float dx, float dy) { placeRoot(root.x() + dx, root.y() + dy); }
    void setPosition(float x, float y) { placeRoot(x - offset.x, y - offset.y); }

    private void placeRoot(float x, float y) {
        float targetX = groundX(x), targetY = groundY(y);
        footLimits.clamp(targetX, targetY, feet);
        // Only convert blocked axes back to root space. Keep free motion bit-exact.
        if (feet.x != targetX) x = feet.x - footOffset.x - ownerOffset.x;
        if (feet.y != targetY) y = feet.y - footOffset.y - ownerOffset.y;
        if (x != root.x() || y != root.y()) root.setPosition(x, y);
    }

    private float groundX(float rootX) { return rootX + ownerOffset.x + footOffset.x; }
    private float groundY(float rootY) { return rootY + ownerOffset.y + footOffset.y; }

    public float footRadius() { return footRadius; }

    public int layer() { return layer; }
}
