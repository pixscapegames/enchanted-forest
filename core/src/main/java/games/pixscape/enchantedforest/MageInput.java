package games.pixscape.enchantedforest;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input.Keys;

import java.util.function.IntPredicate;
import java.util.function.LongSupplier;

import static games.pixscape.enchantedforest.MageActions.*;
import static games.pixscape.enchantedforest.MageLocomotion.*;

/** Combines held keys and gestures before resolving opposite directions or button edges. */
final class MageInput {
    private final IntPredicate keyDown;
    private final LongSupplier clock;
    private final MageIntent intent = new MageIntent();

    MageInput() {
        this(key -> Gdx.input.isKeyPressed(key), System::nanoTime);
    }

    MageInput(IntPredicate keyDown, LongSupplier clock) {
        this.keyDown = keyDown;
        this.clock = clock;
    }

    /** The returned sample is overwritten by the next read. */
    MageIntent read(MageTouchInput touch, boolean canCast) {
        int directions = (keyDown.test(Keys.RIGHT) ? RIGHT : 0)
            | (keyDown.test(Keys.LEFT) ? LEFT : 0)
            | (keyDown.test(Keys.UP) ? UP : 0)
            | (keyDown.test(Keys.DOWN) ? DOWN : 0);
        int buttons = (keyDown.test(Keys.SPACE) ? SPELL : 0)
            | (keyDown.test(Keys.ENTER) ? ROTATION : 0)
            | (keyDown.test(Keys.BACKSPACE) ? INCANTATION : 0)
            | (keyDown.test(Keys.B) ? STAFF : 0);
        if (touch != null) {
            directions |= touch.pollDirection();
            buttons |= touch.pollAction(clock.getAsLong(), canCast);
        }
        return intent.set(directions, buttons);
    }
}
