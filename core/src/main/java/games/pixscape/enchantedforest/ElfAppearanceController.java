package games.pixscape.enchantedforest;

import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.math.Vector2;
import games.pixscape.runtime.api.AnimationFacade;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.api.LayersAPI;
import games.pixscape.runtime.api.ParticleFacade;
import games.pixscape.runtime.api.SpriteFacade;
import games.pixscape.runtime.api.TransformFacade;
import games.pixscape.runtime.engine.PixscapeEngine;
import java.util.Random;

/** One scene-owned pair and one placed puff, both on the Actors layer in Murmures. */
final class ElfAppearanceController {
    static final float ENTER_DISTANCE = 270f, EXIT_DISTANCE = 400f;
    // At walking speed, allow the 0.8 s entrance to finish on a vertical pass.
    static final float BRANCH_ENTER_DISTANCE = 340f;
    private static final float SWITCH_TIME = .50f, DANCE_TIME = .80f;
    private static final float ENTER_MARGIN = .06f, EXIT_MARGIN = .02f;

    private final MagePose mage;
    private final OrthographicCamera camera;
    private final LayersAPI layers;
    private final int mageLayer, oakLayer, elfLayer;
    private final Vector2 feet = new Vector2(), trunk = new Vector2(), center = new Vector2();
    private final Vector2 branch = new Vector2();
    private final float radius, elfX, elfY, halfWidth, halfHeight;
    private final SpriteFacade sprite;
    private final AnimationFacade animation;
    private final ParticleFacade smoke;
    private final ElfDance dance;
    private final GoldLootSystem loot;
    private final Vector2 leftHand = new Vector2(), rightHand = new Vector2();
    private final Vector2 landing = new Vector2();
    private float viewX, viewY;
    private boolean visible, requested;
    private double transitionTime, poseRemaining;

    ElfAppearanceController(PixscapeEngine engine, MageController controller, GoldLootSystem loot) {
        this.loot = loot;
        mage = controller.transform();
        camera = engine.getCamera();
        layers = engine.api().layers();
        EntityRef oak = engine.api().entities().requireName("vieux_chene");
        EntityRef elves = engine.api().entities().requireName("elfes");
        EntityRef puff = engine.api().entities().requireName("fumee_elfes_duo");
        mageLayer = controller.actor().renderOrder().layerIndex();
        oakLayer = oak.renderOrder().layerIndex();
        elfLayer = elves.renderOrder().layerIndex();

        // Footprint offsets are already world pixels, rotated around the owner's pivot.
        radius = oak.spatial().footprintRadius();
        trunk.set(oak.spatial().footprintOffsetX(), oak.spatial().footprintOffsetY())
            .rotateRad(oak.transform().rotationRad()).add(oak.transform().x(), oak.transform().y());

        // Both dances, including the jump, use the same untrimmed rectangle. The duo is static.
        TransformFacade t = elves.transform();
        float w = elves.geometry().width(), h = elves.geometry().height();
        t.localToWorld(w * .5f - t.originX(), h * .5f - t.originY(), center);
        elfX = center.x;
        elfY = center.y;
        Vector2 axisX = t.localVectorToWorld(w * .5f, 0, new Vector2());
        Vector2 axisY = t.localVectorToWorld(0, h * .5f, new Vector2());
        halfWidth = Math.abs(axisX.x) + Math.abs(axisY.x);
        halfHeight = Math.abs(axisX.y) + Math.abs(axisY.y);
        // Inner palms in the shared opening pose (288 x 152, measured from bottom left).
        t.localToWorld(98 - t.originX(), 49 - t.originY(), leftHand);
        t.localToWorld(185 - t.originX(), 49 - t.originY(), rightHand);

        sprite = elves.sprite().setVisible(false);
        animation = elves.animation();
        dance = new ElfDance(animation, new Random());
        animation.pause();
        smoke = puff.particles();
        if (!smoke.exists()) throw new IllegalStateException("Missing placed fumee_elfes_duo emitter");
        smoke.setLooping(false).setAutoStart(false).pause();
    }

    void update(float delta) {
        float lastX = center.x, lastY = center.y;
        layers.cameraCenter(elfLayer, center);
        float hw = camera.viewportWidth * camera.zoom * .5f;
        float hh = camera.viewportHeight * camera.zoom * .5f;
        // Resizing or resuming must not turn a camera correction into a travel velocity.
        boolean tracking = delta > 0 && hw == viewX && hh == viewY;
        viewX = hw;
        viewY = hh;
        if (delta <= 0) return;
        float lead = tracking ? SWITCH_TIME / delta : 0;
        float aheadX = center.x + (center.x - lastX) * lead;
        float aheadY = center.y + (center.y - lastY) * lead;
        feet.set(mage.groundX(), mage.groundY());
        if (mageLayer != oakLayer) layers.convertPoint(mageLayer, oakLayer, feet);
        float trunkDistance = feet.dst(trunk) - radius;
        // The pair is beyond the trunk's approach radius. Cover the occupied span
        // of the branch without increasing reach on the opposite side of the tree.
        branch.set(elfX, elfY);
        if (elfLayer != oakLayer) layers.convertPoint(elfLayer, oakLayer, branch);
        float left = Math.min(trunk.x, branch.x - halfWidth);
        float right = Math.max(trunk.x, branch.x + halfWidth);
        float branchDistance = feet.dst(Math.max(left, Math.min(right, feet.x)), branch.y);
        boolean near = trunkDistance <= ENTER_DISTANCE || branchDistance <= BRANCH_ENTER_DISTANCE;
        boolean far = trunkDistance > EXIT_DISTANCE && branchDistance > EXIT_DISTANCE;
        boolean framed = fits(center.x, center.y, ENTER_MARGIN);
        boolean enter = near && framed && fits(aheadX, aheadY, ENTER_MARGIN);
        boolean leave = far || !fits(center.x, center.y, EXIT_MARGIN)
            || !fits(aheadX, aheadY, EXIT_MARGIN);

        // A reversal before the switch just cancels the request. The existing puff runs out.
        boolean show = requested ? !leave && (visible || framed) : enter;
        if (requested != show) {
            requested = show;
            transitionTime = 0;
            if (requested != visible) smoke.restart();
        }
        advance(delta);
    }

    private void advance(float delta) {
        double visibleTime = delta;
        if (requested != visible) {
            transitionTime += delta;
            if ((float) transitionTime >= SWITCH_TIME) {
                visible = requested;
                sprite.setVisible(visible);
                animation.pause();
                visibleTime = Math.max(0, transitionTime - SWITCH_TIME);
                transitionTime = 0;
                poseRemaining = visible ? DANCE_TIME - SWITCH_TIME : 0;
                if (visible) animation.setStateTime(0);
            }
        }
        if (!visible) return;
        if (poseRemaining > 0) {
            poseRemaining -= visibleTime;
            // Runtime advances playing clips by the entire delta. Sample only the part
            // past the dance cue on this tick, then resume normal playback next tick.
            if (poseRemaining <= 0) {
                animation.setStateTime((float) -poseRemaining);
                if (requested && !loot.elfGiftGiven()) throwGift((float) -poseRemaining);
                poseRemaining = 0;
            }
            return;
        }
        // An exit puff may already be underway on a short crossing. Keep dancing
        // until the actual hide, which clears the pose timer and pauses playback.
        if (!animation.isPlaying()) animation.play();
        dance.update(delta);
    }

    private void throwGift(float age) {
        // The roots extend past the footprint. Land on the clear patch on the branch side.
        float side = branch.x < trunk.x ? -1 : 1;
        landing.set(trunk.x + side * (radius + 165f), trunk.y - 20f);
        layers.convertPoint(oakLayer, mageLayer, landing);
        layers.convertPoint(elfLayer, mageLayer, leftHand);
        layers.convertPoint(elfLayer, mageLayer, rightHand);
        loot.giveElfGift(LootKind.DIAMOND, landing, leftHand, rightHand, age);
    }

    private boolean fits(float x, float y, float margin) {
        return Math.abs(elfX - x) + halfWidth <= viewX * (1 - 2 * margin)
            && Math.abs(elfY - y) + halfHeight <= viewY * (1 - 2 * margin);
    }
}
