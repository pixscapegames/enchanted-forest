package games.pixscape.enchantedforest.forest.mage;

import static games.pixscape.enchantedforest.forest.mage.MageActions.*;
import static games.pixscape.enchantedforest.forest.mage.MageLocomotion.*;

/** Replays Android events with a deterministic clock, including events batched in one frame. */
public final class MageTouchInputTest {
    private static int assertions;
    private static long now;

    public static void main(String[] args) {
        steering();
        casting();
        interruptions();
        System.out.println("MageTouchInputTest: " + assertions + " assertions passed");
    }

    private static void steering() {
        MageTouchInput touch = new MageTouchInput(2, () -> now);
        down(touch, 0, 100, 100);
        touch.touchDragged(120, 100, 0);
        check(touch.pollDirection() == 0, "density-scaled dead zone");
        touch.touchDragged(160, 90, 0);
        check(touch.pollDirection() == RIGHT && touch.pollDirection() == RIGHT, "hold to keep walking");
        check(!touch.touchDown(0, 0, 1, 0) && !touch.touchUp(0, 0, 1, 0), "ignore other fingers");
        touch.touchDragged(60, 60, 0);
        check(touch.pollDirection() == (LEFT | UP), "steer diagonally with screen Y inverted");
        touch.touchDragged(100, 160, 0);
        check(touch.pollDirection() == DOWN, "change direction while holding");
        up(touch, 100, 100, 160);
        check(touch.pollDirection() == 0 && action(touch, 500) == 0, "release stops without casting");

        down(touch, 600, 100, 100);
        touch.touchDragged(50, 100, 0);
        touch.touchDragged(100, 100, 0);
        up(touch, 680, 100, 100);
        check(touch.pollDirection() == 0 && action(touch, 1000) == 0, "return to origin never becomes a tap");
        down(touch, 1100, 100, 100);
        up(touch, 1150, 100, 40);
        check(touch.pollDirection() == UP && touch.pollDirection() == 0, "short swipe between frames");
        check(action(touch, 1500) == 0, "short swipe never casts");
    }

    private static void casting() {
        MageTouchInput touch = new MageTouchInput(1, () -> now);
        down(touch, 0, 100, 100);
        up(touch, 50, 104, 98);
        check(action(touch, 299) == 0, "wait for second tap");
        check(action(touch, 301) == SPELL && action(touch, 302) == 0, "one lightning cast despite jitter");

        down(touch, 1000, 100, 100);
        up(touch, 1050, 100, 100);
        down(touch, 1299, 112, 90);
        check(action(touch, 1320) == 0, "second press reserves the double tap past the deadline");
        up(touch, 1370, 112, 90);
        check(action(touch, 1370) == INCANTATION && action(touch, 1800) == 0, "only incantation");

        down(touch, 2000, 100, 100);
        up(touch, 2050, 100, 100);
        down(touch, 2100, 100, 100);
        up(touch, 2150, 100, 100);
        check(action(touch, 2600) == INCANTATION, "batched taps use event timestamps");
        down(touch, 3000, 100, 100);
        up(touch, 3050, 100, 100);
        down(touch, 3100, 300, 100);
        up(touch, 3150, 300, 100);
        check(action(touch, 3200) == SPELL, "distant taps do not form a double tap");
        down(touch, 4000, 100, 100);
        up(touch, 4400, 100, 100);
        check(action(touch, 4800) == 0, "long press does not cast");
    }

    private static void interruptions() {
        MageTouchInput touch = new MageTouchInput(1, () -> now);
        down(touch, 0, 100, 100);
        up(touch, 50, 100, 100);
        touch.reset();
        check(action(touch, 500) == 0, "pause discards pending tap");
        down(touch, 600, 100, 100);
        touch.touchDragged(50, 100, 0);
        touch.touchCancelled(50, 100, 0, 0);
        check(touch.pollDirection() == 0 && action(touch, 1000) == 0, "cancel stops steering");
        down(touch, 1100, 100, 100);
        up(touch, 1150, 100, 100);
        check(touch.pollAction(1200_000_000L, false) == 0 && action(touch, 1500) == 0,
            "a hit or active spell discards delayed input");
    }

    private static void down(MageTouchInput touch, int ms, int x, int y) {
        now = ms * 1_000_000L;
        check(touch.touchDown(x, y, 0, 0), "finger accepted");
    }

    private static void up(MageTouchInput touch, int ms, int x, int y) {
        now = ms * 1_000_000L;
        check(touch.touchUp(x, y, 0, 0), "finger released");
    }

    private static int action(MageTouchInput touch, int ms) {
        return touch.pollAction(ms * 1_000_000L, true);
    }

    private static void check(boolean ok, String message) {
        assertions++;
        if (!ok) throw new AssertionError(message);
    }
}
