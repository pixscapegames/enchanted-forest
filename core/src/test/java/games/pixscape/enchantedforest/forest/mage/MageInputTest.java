package games.pixscape.enchantedforest.forest.mage;

import com.badlogic.gdx.Input.Keys;

import static games.pixscape.enchantedforest.forest.mage.MageActions.*;
import static games.pixscape.enchantedforest.forest.mage.MageLocomotion.*;

/** Sample the real input path with a simulated keyboard and nanosecond clock. */
public final class MageInputTest {
    private final boolean[] keys = new boolean[256];
    private long now;
    private final MageInput input = new MageInput(key -> keys[key], () -> now);
    private final MageTouchInput touch = new MageTouchInput(1, () -> now);
    private int assertions;

    public static void main(String[] args) {
        MageInputTest test = new MageInputTest();
        test.directions();
        test.gestures();
        test.buttons();
        test.chantKeyboard();
        test.interruptions();
        System.out.println("MageInputTest: " + test.assertions + " assertions passed");
    }

    private void directions() {
        MageIntent sample = input.read(null, true);
        check(sample.activeDirections == 0 && sample.buttons == 0, "idle");
        for (int mask = 0; mask < 16; mask++) {
            keys[Keys.RIGHT] = (mask & RIGHT) != 0;
            keys[Keys.LEFT] = (mask & LEFT) != 0;
            keys[Keys.UP] = (mask & UP) != 0;
            keys[Keys.DOWN] = (mask & DOWN) != 0;
            int horizontal = mask & (RIGHT | LEFT);
            int vertical = mask & (UP | DOWN);
            if (horizontal == (RIGHT | LEFT)) horizontal = 0;
            if (vertical == (UP | DOWN)) vertical = 0;
            int x = horizontal == 0 ? 0 : horizontal == RIGHT ? 1 : -1;
            int y = vertical == 0 ? 0 : vertical == UP ? 1 : -1;
            check(input.read(null, true) == sample, "sample reused");
            check(sample.heldDirections == mask && sample.activeDirections == (horizontal | vertical), "opposites");
            check(sample.x == x && sample.y == y && sample.buttons == 0, "keyboard axes");
            check(sample.scale == (x * y == 0 ? 1f : .70710678f), "diagonal scale");
        }
        keys[Keys.RIGHT] = keys[Keys.LEFT] = keys[Keys.UP] = keys[Keys.DOWN] = false;
        check(input.read(null, true).heldDirections == 0 && sample.x == 0 && sample.y == 0, "released");
    }

    private void gestures() {
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) {
                keys[Keys.LEFT] = x < 0;
                keys[Keys.RIGHT] = x > 0;
                keys[Keys.UP] = y > 0;
                keys[Keys.DOWN] = y < 0;
                int keyboard = input.read(null, true).heldDirections;
                keys[Keys.RIGHT] = keys[Keys.LEFT] = keys[Keys.UP] = keys[Keys.DOWN] = false;
                touch.touchDown(100, 100, 0, 0);
                touch.touchDragged(100 + x * 20, 100 - y * 20, 0);
                MageIntent drag = input.read(touch, true);
                check(drag.heldDirections == keyboard && drag.x == x && drag.y == y, "same eight sectors and idle");
                touch.touchCancelled(0, 0, 0, 0);
                check(input.read(touch, true).heldDirections == 0, "cancel stops steering");
            }
        }
        touch.touchDown(0, 0, 0, 0);
        touch.touchDragged(-11, 0, 0);
        check(input.read(touch, true).x == 0, "inside dead zone");
        touch.touchDragged(-12, 0, 0);
        keys[Keys.RIGHT] = keys[Keys.UP] = true;
        MageIntent mixed = input.read(touch, false);
        check(mixed.heldDirections == (LEFT | RIGHT | UP) && mixed.activeDirections == UP,
            "merge before cancelling, steering still active while busy");
        keys[Keys.RIGHT] = keys[Keys.UP] = false;
        check(input.read(touch, true).x == -1, "touch survives keyboard release");
        touch.touchUp(-12, 0, 0, 0);
        touch.touchDown(0, 0, 0, 0);
        touch.touchUp(0, 20, 0, 0);
        check(input.read(touch, true).y == -1 && input.read(touch, true).y == 0, "short swipe read once");
    }

    private void buttons() {
        MageActions actions = new MageActions(1, .5f, 1, .5f);
        keys[Keys.SPACE] = true;
        int spell = input.read(null, true).buttons;
        keys[Keys.SPACE] = false;
        tap();
        now += 250_000_000L;
        check(input.read(touch, true).buttons == 0, "double tap window includes its endpoint");
        now++;
        check(input.read(touch, true).buttons == spell && spell == SPELL, "tap equals Space");
        check(input.read(touch, true).buttons == 0, "tap consumed once");

        keys[Keys.BACKSPACE] = true;
        check(input.read(null, true).buttons == 0, "Backspace has no action");
        keys[Keys.BACKSPACE] = false;
        keys[Keys.I] = true;
        int chant = input.read(null, true).buttons;
        keys[Keys.I] = false;
        tap();
        tap();
        check(input.read(touch, true).buttons == chant && chant == INCANTATION, "double tap equals I");

        keys[Keys.B] = keys[Keys.ENTER] = true;
        tap();
        now += 300_000_000L;
        MageIntent sample = input.read(touch, true);
        check(sample.buttons == (ROTATION | STAFF | SPELL), "keyboard and touch combine");
        actions.update(1, sample.buttons);
        check(actions.started == Action.SPELL && actions.emit, "touch spell takes priority over Enter and B");
        actions.update(1, input.read(touch, true).buttons);
        check(actions.started == Action.NONE && sample.buttons == (ROTATION | STAFF), "held losers never retrigger");
        keys[Keys.ENTER] = false;
        check(input.read(touch, true).buttons == STAFF, "B alone");
        actions.update(0, sample.buttons);
        keys[Keys.ENTER] = true;
        tap();
        tap();
        actions.update(0, input.read(touch, true).buttons);
        check(actions.started == Action.ROTATION, "fresh Enter takes priority over double tap");
        keys[Keys.ENTER] = keys[Keys.B] = false;
        check(input.read(touch, false).buttons == 0, "no stale action");
    }

    private void chantKeyboard() {
        MageActions actions = new MageActions(1, .5f, 1, .5f);
        keys[Keys.I] = true;
        for (int i = 0; i < 40; i++) {
            actions.update(.125f, input.read(null, true).buttons);
            check(actions.incantationStep == .125f, "five seconds of chanting");
        }
        check(actions.ended == Action.INCANTATION, "chant ends at five seconds");
        actions.update(.125f, input.read(null, true).buttons);
        check(actions.current() == Action.NONE, "holding I cannot restart the chant");
        actions.suspend();
        actions.update(0, input.read(null, true).buttons);
        check(actions.current() == Action.NONE, "held I ignored on focus return");
        keys[Keys.I] = false;
        actions.update(0, input.read(null, true).buttons);
        keys[Keys.I] = true;
        actions.update(.125f, input.read(null, true).buttons);
        check(actions.started == Action.INCANTATION, "release and press I again");
        keys[Keys.I] = false;
    }

    private void interruptions() {
        tap();
        touch.touchDown(0, 0, 0, 0);
        touch.touchDragged(20, 0, 0);
        now += 300_000_000L;
        MageIntent sample = input.read(touch, true);
        check(sample.x == 1 && sample.buttons == SPELL, "second tap became drag, first tap survives");
        touch.reset();
        tap();
        keys[Keys.SPACE] = true;
        check(input.read(touch, false).buttons == SPELL, "busy mage still observes held keyboard buttons");
        keys[Keys.SPACE] = false;
        now += 300_000_000L;
        check(input.read(touch, true).buttons == 0, "busy tap never queued");
        touch.touchDown(0, 0, 0, 0);
        input.read(touch, false);
        touch.touchUp(0, 0, 0, 0);
        now += 300_000_000L;
        check(input.read(touch, true).buttons == 0, "a tap begun while busy cannot finish after recovery");
        tap();
        tap();
        check(input.read(touch, false).buttons == 0 && input.read(touch, true).buttons == 0,
            "a rejected double tap cannot turn into a delayed chant");

        MageLocomotion motion = new MageLocomotion(.4f, .7f);
        MageActions actions = new MageActions(1, .5f, 1, .5f);
        motion.suspend();
        actions.suspend();
        keys[Keys.RIGHT] = keys[Keys.LEFT] = keys[Keys.B] = keys[Keys.SPACE] = true;
        motion.update(input.read(touch, true), .1f);
        actions.update(0, sample.buttons);
        check(motion.dx == 0 && actions.started == Action.NONE, "focus return suppresses held input");
        keys[Keys.LEFT] = keys[Keys.SPACE] = false;
        motion.update(input.read(touch, true), .1f);
        actions.update(0, sample.buttons);
        keys[Keys.SPACE] = true;
        actions.update(0, input.read(touch, true).buttons);
        check(motion.dx == 0 && actions.started == Action.NONE, "partial release cannot rearm");
        keys[Keys.RIGHT] = keys[Keys.B] = keys[Keys.SPACE] = false;
        motion.update(input.read(touch, true), .1f);
        actions.update(0, sample.buttons);
        keys[Keys.RIGHT] = keys[Keys.SPACE] = true;
        motion.update(input.read(touch, true), .1f);
        actions.update(0, sample.buttons);
        check(motion.dx == 1 && actions.started == Action.SPELL, "fresh presses after full release");
    }

    private void tap() {
        touch.touchDown(0, 0, 0, 0);
        now += 10_000_000L;
        touch.touchUp(0, 0, 0, 0);
    }

    private void check(boolean ok, String message) {
        assertions++;
        if (!ok) throw new AssertionError(message);
    }
}
