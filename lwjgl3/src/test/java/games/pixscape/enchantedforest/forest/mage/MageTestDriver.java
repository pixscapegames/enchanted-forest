package games.pixscape.enchantedforest.forest.mage;

import com.badlogic.gdx.InputProcessor;
import games.pixscape.enchantedforest.forest.terrain.ForestBounds;
import games.pixscape.runtime.engine.PixscapeEngine;

/** Test-only input masks and pose controls for cross-feature Desktop scenarios. */
public final class MageTestDriver {
    private MageTestDriver() {}

    public static int left() { return MageLocomotion.LEFT; }
    public static int right() { return MageLocomotion.RIGHT; }
    public static int up() { return MageLocomotion.UP; }
    public static int down() { return MageLocomotion.DOWN; }
    public static int staff() { return MageActions.STAFF; }
    public static int spell() { return MageActions.SPELL; }
    public static int spin() { return MageActions.ROTATION; }
    public static int chant() { return MageActions.INCANTATION; }
    public static int releaseFrame() { return MageEffects.RELEASE_FRAME; }
    public static float walkSpeed() { return MageController.MOVE_SPEED; }

    public static void stepMage(MageController mage, float seconds, int keys, int buttons) {
        mage.update(seconds, keys, buttons);
    }

    public static void stepMage(MageController mage, float seconds, int keys) {
        mage.update(seconds, keys);
    }

    public static void cancel(MageController mage) { mage.cancelAction(); }
    public static float rotation(MagePose pose) { return pose.rotationRad(); }
    public static boolean hurt(MageController mage) { return mage.isHurt(); }
    public static int emissions(MageController mage) { return mage.effects().totalEmissions; }
    public static boolean hasVortex(MageController mage) { return mage.effects().hasVortex(); }
    public static void emit(MageController mage, boolean left, float age) { mage.effects().emit(left, age); }

    public static MagePose poseOf(PixscapeEngine engine) {
        return new MagePose(engine.api().entities().requireName("mage"), ForestBounds.fromGround(engine));
    }

    public static void moveBy(MagePose pose, float dx, float dy) { pose.moveBy(dx, dy); }
    public static void placeAt(MagePose pose, float x, float y) { pose.setPosition(x, y); }

    public static int direction(InputProcessor input) { return ((MageTouchInput) input).pollDirection(); }
    public static int action(InputProcessor input) { return ((MageTouchInput) input).pollAction(Long.MAX_VALUE, true); }
}
