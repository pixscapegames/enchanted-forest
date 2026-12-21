package games.pixscape.enchantedforest.forest.monsters;

import com.badlogic.gdx.math.Affine2;
import games.pixscape.runtime.api.MemberPlacement;

/** Cold calibration from the real exported hierarchy, without a hidden probe instance. */
final class MonsterGeometry {
    static final float FOOT_IMAGE_Y = .18f, RADIUS_IMAGE_WIDTH = .235f;
    float footX, footY, radius, footprintX, footprintY, scaleX, scaleY, travelExtent, visualPivotX, visualPivotY;
    float reachRadius;
    final float[] image = new float[4], body = new float[4]; // minX,minY,maxX,maxY, relative to ground contact
    final float width, height;

    MonsterGeometry(MemberPlacement member, float size) {
        width = member.width;
        height = member.height;
        if (!(width > 0 && height > 0)) throw new IllegalStateException("Missing monster visual dimensions");
        Affine2 frame = member.frame;
        scaleX = member.scaleX;
        scaleY = member.scaleY;
        float rotation = member.rotationRad;
        float anchorX = member.x, anchorY = member.y;
        if (member.footprint == MemberPlacement.Footprint.NONE) {
            footprintX = (width * .5f - member.originX) * scaleX;
            footprintY = (height * FOOT_IMAGE_Y - member.originY) * scaleY;
            radius = width * RADIUS_IMAGE_WIDTH * Math.abs(scaleX);
        } else {
            // Mirror the explicit footprint resize at spawn. Visual scale does not resize Spatial.
            anchorX = member.ownerX;
            anchorY = member.ownerY;
            rotation = member.ownerRotationRad;
            footprintX = member.footprintOffsetX * size;
            footprintY = member.footprintOffsetY * size;
            radius = member.footprintRadius * size;
        }
        float c = (float) Math.cos(rotation), s = (float) Math.sin(rotation);
        footX = anchorX + footprintX * c - footprintY * s;
        footY = anchorY + footprintX * s + footprintY * c;
        // A narrow depth-order footprint must not force the visible bodies to overlap before attacking.
        reachRadius = Math.max(radius, width * RADIUS_IMAGE_WIDTH * Math.abs(scaleX));
        float dx = footX - frame.m02, dy = footY - frame.m12;
        float determinant = frame.m00 * frame.m11 - frame.m01 * frame.m10;
        visualPivotX = member.originX + (frame.m11 * dx - frame.m01 * dy) / determinant;
        visualPivotY = member.originY + (frame.m00 * dy - frame.m10 * dx) / determinant;
        rectangle(member, 0, 0, width, height, image);
        for (int i = 0; i < 4; i++) {
            float x = image[(i & 1) == 0 ? 0 : 2], y = image[(i & 2) == 0 ? 1 : 3];
            travelExtent = Math.max(travelExtent, (float) Math.sqrt(x * x + y * y));
        }
        // Stable torso/limbs envelope, excluding the transparent image border and horn tips.
        rectangle(member, width * .15f, height * .15f,
            width * .85f, height * .77f, body);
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
    private void rectangle(MemberPlacement member, float x1, float y1, float x2, float y2, float[] out) {
        Affine2 f = member.frame;
        out[0] = out[1] = Float.MAX_VALUE;
        out[2] = out[3] = -Float.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            float x = ((i & 1) == 0 ? x1 : x2) - member.originX;
            float y = ((i & 2) == 0 ? y1 : y2) - member.originY;
            float wx = f.m00 * x + f.m01 * y + f.m02 - footX;
            float wy = f.m10 * x + f.m11 * y + f.m12 - footY;
            out[0] = Math.min(out[0], wx); out[1] = Math.min(out[1], wy);
            out[2] = Math.max(out[2], wx); out[3] = Math.max(out[3], wy);
        }
    }
}
