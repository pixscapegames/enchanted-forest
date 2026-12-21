package games.pixscape.enchantedforest.forest;

import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import games.pixscape.enchantedforest.forest.loot.LootSystem;
import games.pixscape.enchantedforest.forest.mage.MageController;
import games.pixscape.enchantedforest.forest.mage.MagePose;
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
    // Murmures at 1280 x 720: the former trunk threshold was 413.10156 world units.
    private static final float RADIUS_FRACTION = .40162653f;
    private static final float SWITCH_TIME = .50f, DANCE_TIME = .80f;

    private final MagePose mage;
    private final Rectangle visibleArea = new Rectangle();
    private final LayersAPI layers;
    private final int oakLayer, elfLayer;
    private final Vector2 feet = new Vector2(), trunk = new Vector2();
    private final float trunkRadius;
    private float shortSide, radiusSquared;
    private final SpriteFacade sprite;
    private final AnimationFacade animation;
    private final ParticleFacade smoke;
    private final ElfDance dance;
    private final LootSystem loot;
    private final Vector2 leftHand = new Vector2(), rightHand = new Vector2();
    private final Vector2 landing = new Vector2();
    private boolean visible, requested;
    private double transitionTime, poseRemaining;

    ElfAppearanceController(PixscapeEngine engine, MageController controller, LootSystem loot) {
        this.loot = loot;
        mage = controller.transform();
        layers = engine.api().layers();
        EntityRef oak = engine.api().entities().requireName("vieux_chene");
        EntityRef elves = engine.api().entities().requireName("elfes");
        EntityRef puff = engine.api().entities().requireName("fumee_elfes_duo");
        oakLayer = oak.renderOrder().layerIndex();
        elfLayer = elves.renderOrder().layerIndex();

        if (!oak.spatial().center(trunk)) {
            throw new IllegalStateException("Missing oak footprint");
        }
        trunkRadius = oak.spatial().resolvedOwner().spatial().footprintRadius();
        updateRadius();

        // The duo is static. Its center determines which side of the tree receives the gift.
        TransformFacade t = elves.transform();
        t.center(landing);
        // Inner palms in the shared opening pose (288 x 152, measured from bottom left).
        t.imageToWorld(98, 49, leftHand);
        t.imageToWorld(185, 49, rightHand);

        sprite = elves.sprite().setVisible(false);
        animation = elves.animation();
        dance = new ElfDance(animation, new Random());
        animation.pause();
        smoke = puff.particles();
        if (!smoke.exists()) throw new IllegalStateException("Missing placed fumee_elfes_duo emitter");
        smoke.setLooping(false).setAutoStart(false).pause();
    }

    void update(float delta) {
        updateRadius();
        if (delta <= 0) return;

        feet.set(mage.groundX(), mage.groundY());
        if (mage.layer() != oakLayer) layers.convertPoint(mage.layer(), oakLayer, feet);
        boolean inside = feet.dst2(trunk) <= radiusSquared;
        if (inside != requested) {
            requested = inside;
            transitionTime = 0;
            // Reversing before the switch cancels it and lets the existing puff finish.
            if (requested != visible) smoke.restart();
        }
        advance(delta);
    }

    private void updateRadius() {
        layers.visibleBounds(oakLayer, visibleArea);
        float side = Math.min(visibleArea.width, visibleArea.height);
        if (side == shortSide) return;
        shortSide = side;
        float radius = RADIUS_FRACTION * side;
        radiusSquared = radius * radius;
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
        if (elfLayer != oakLayer) layers.convertPoint(elfLayer, oakLayer, landing);
        float side = landing.x < trunk.x ? -1 : 1;
        landing.set(trunk.x + side * (trunkRadius + 165f), trunk.y - 20f);
        layers.convertPoint(oakLayer, mage.layer(), landing);
        layers.convertPoint(elfLayer, mage.layer(), leftHand);
        layers.convertPoint(elfLayer, mage.layer(), rightHand);
        loot.giveElfGift(landing, leftHand, rightHand, age);
    }
}
