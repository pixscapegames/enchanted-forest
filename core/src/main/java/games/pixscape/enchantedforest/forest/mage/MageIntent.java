package games.pixscape.enchantedforest.forest.mage;

import static games.pixscape.enchantedforest.forest.mage.MageLocomotion.*;

/** One input sample. Keep held directions even when opposite inputs cancel movement. */
final class MageIntent {
    private static final float DIAGONAL = (float) (1.0 / Math.sqrt(2.0));

    int heldDirections, buttons;
    int activeDirections;
    int x, y;
    float scale = 1f;

    MageIntent set(int directions, int buttons) {
        heldDirections = directions;
        this.buttons = buttons;
        x = ((directions & RIGHT) != 0 ? 1 : 0) - ((directions & LEFT) != 0 ? 1 : 0);
        y = ((directions & UP) != 0 ? 1 : 0) - ((directions & DOWN) != 0 ? 1 : 0);
        activeDirections = (x > 0 ? RIGHT : x < 0 ? LEFT : 0) | (y > 0 ? UP : y < 0 ? DOWN : 0);
        scale = x != 0 && y != 0 ? DIAGONAL : 1f;
        return this;
    }
}
