package games.pixscape.enchantedforest;

import com.badlogic.gdx.math.Affine2;
import games.pixscape.runtime.component.TransformComponent;
import games.pixscape.runtime.gameobject.GameObjectAsset;
import games.pixscape.runtime.gameobject.GameObjectAsset.GameObjectEntityData;
import games.pixscape.runtime.gameobject.GameObjectAsset.TransformData;
import games.pixscape.runtime.hierarchy.GameObjectTransformMath;

/** Cold calibration from the real exported hierarchy, without a hidden probe instance. */
final class MonsterGeometry {
    static final float FOOT_IMAGE_Y = .18f, RADIUS_IMAGE_WIDTH = .235f;
    float footX, footY, radius, footprintX, footprintY, scaleX, scaleY, travelExtent, visualPivotX, visualPivotY;
    float reachRadius;
    final float[] image = new float[4], body = new float[4]; // minX,minY,maxX,maxY, relative to ground contact
    final GameObjectEntityData visual;
    MonsterGeometry(GameObjectAsset asset) { this(asset, 1); }
    MonsterGeometry(GameObjectAsset asset, float size) { this(asset, size, MonsterKind.MONSTER.member); }
    MonsterGeometry(GameObjectAsset asset, float size, String memberName) {
        GameObjectEntityData root = null, member = null;
        for (GameObjectEntityData node : asset.entities) {
            if (node.sourceEntityId == asset.rootSourceEntityId) root = node;
            if (node.identity != null && memberName.equals(node.identity.name)) {
                if (member != null) throw new IllegalStateException("Ambiguous " + memberName);
                member = node;
            }
        }
        if (root == null || member == null || member.parentSourceEntityId != root.sourceEntityId
                || member.dimensions == null || member.animation == null)
            throw new IllegalStateException("Expected " + memberName + " directly under its GameObject root");
        visual = member;
        TransformComponent rootTransform = transform(root.transform);
        rootTransform.scaleX *= size; rootTransform.scaleY *= size;
        Affine2 frame = GameObjectTransformMath.toFrame(rootTransform, new Affine2());
        GameObjectTransformMath.multiply(frame,
            GameObjectTransformMath.toMemberFrame(transform(member.transform), false, new Affine2()), frame);
        scaleX = rootTransform.scaleX * member.transform.scaleX;
        scaleY = rootTransform.scaleY * member.transform.scaleY;
        float rotation = root.transform.rotationRad + member.transform.rotationRad;
        footprintX = (member.dimensions.width * .5f - member.transform.originX) * scaleX;
        footprintY = (member.dimensions.height * FOOT_IMAGE_Y - member.transform.originY) * scaleY;
        radius = member.dimensions.width * RADIUS_IMAGE_WIDTH * Math.abs(scaleX);
        if (member.spatialFootprint != null) {
            footprintX = member.spatialFootprint.localOffsetXPx * size;
            footprintY = member.spatialFootprint.localOffsetYPx * size;
            radius = member.spatialFootprint.radiusPx * size;
        }
        footX = frame.m02 + footprintX * (float) Math.cos(rotation) - footprintY * (float) Math.sin(rotation);
        footY = frame.m12 + footprintX * (float) Math.sin(rotation) + footprintY * (float) Math.cos(rotation);
        // A visual can inherit Spatial from the GameObject root. Keep that authored owner,
        // rather than adding a competing footprint to the animation child.
        if (member.spatialFootprint == null && root.spatialFootprint != null) {
            float c = (float) Math.cos(root.transform.rotationRad), s = (float) Math.sin(root.transform.rotationRad);
            footX = (root.spatialFootprint.localOffsetXPx * c - root.spatialFootprint.localOffsetYPx * s) * size;
            footY = (root.spatialFootprint.localOffsetXPx * s + root.spatialFootprint.localOffsetYPx * c) * size;
            radius = root.spatialFootprint.radiusPx * size;
        }
        // A narrow depth-order footprint must not force the visible bodies to overlap before attacking.
        reachRadius = Math.max(radius, member.dimensions.width * RADIUS_IMAGE_WIDTH * Math.abs(scaleX));
        float dx = footX - frame.m02, dy = footY - frame.m12;
        float determinant = frame.m00 * frame.m11 - frame.m01 * frame.m10;
        visualPivotX = member.transform.originX + (frame.m11 * dx - frame.m01 * dy) / determinant;
        visualPivotY = member.transform.originY + (frame.m00 * dy - frame.m10 * dx) / determinant;
        rectangle(frame, 0, 0, member.dimensions.width, member.dimensions.height, image);
        for (int i = 0; i < 4; i++) {
            float x = image[(i & 1) == 0 ? 0 : 2], y = image[(i & 2) == 0 ? 1 : 3];
            travelExtent = Math.max(travelExtent, (float) Math.sqrt(x * x + y * y));
        }
        // Stable torso/limbs envelope, excluding the transparent image border and horn tips.
        rectangle(frame, member.dimensions.width * .15f, member.dimensions.height * .15f,
            member.dimensions.width * .85f, member.dimensions.height * .77f, body);
    }
    void bodyAtAngle(float degrees, float[] out) {
        float c = (float) Math.cos(Math.toRadians(degrees)), s = (float) Math.sin(Math.toRadians(degrees));
        out[0] = out[1] = Float.MAX_VALUE; out[2] = out[3] = -Float.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            float x = body[(i & 1) == 0 ? 0 : 2], y = body[(i & 2) == 0 ? 1 : 3];
            float rx = x * c - y * s, ry = x * s + y * c;
            out[0] = Math.min(out[0], rx); out[1] = Math.min(out[1], ry);
            out[2] = Math.max(out[2], rx); out[3] = Math.max(out[3], ry);
        }
    }
    private void rectangle(Affine2 f, float x1, float y1, float x2, float y2, float[] out) {
        out[0] = out[1] = Float.MAX_VALUE;
        out[2] = out[3] = -Float.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            float x = ((i & 1) == 0 ? x1 : x2) - visual.transform.originX;
            float y = ((i & 2) == 0 ? y1 : y2) - visual.transform.originY;
            float wx = f.m00 * x + f.m01 * y + f.m02 - footX;
            float wy = f.m10 * x + f.m11 * y + f.m12 - footY;
            out[0] = Math.min(out[0], wx); out[1] = Math.min(out[1], wy);
            out[2] = Math.max(out[2], wx); out[3] = Math.max(out[3], wy);
        }
    }
    private static TransformComponent transform(TransformData d) {
        TransformComponent t = new TransformComponent();
        t.x = d.x; t.y = d.y; t.originX = d.originX; t.originY = d.originY;
        t.scaleX = d.scaleX; t.scaleY = d.scaleY; t.rotationRad = d.rotationRad;
        return t;
    }
}
