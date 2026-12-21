package games.pixscape.enchantedforest.forest.mage;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.InputMultiplexer;
import com.badlogic.gdx.InputProcessor;

import java.util.function.IntPredicate;
import java.util.function.LongSupplier;

import static games.pixscape.enchantedforest.forest.mage.MageActions.*;
import static games.pixscape.enchantedforest.forest.mage.MageLocomotion.*;

/** Combines held keys and gestures before resolving opposite directions or button edges. */
public final class MageInput {
    private final IntPredicate keyDown;
    private final LongSupplier clock;
    private final MageIntent intent = new MageIntent();

    private MageTouchInput touch;
    private InputMultiplexer androidInput;
    private InputProcessor previousInput;

    public MageInput() {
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

    public void updateMage(MageController mage, float seconds) {
        // While busy, keep steering but discard taps that cannot start a spell.
        mage.update(seconds, read(touch, mage.canStartAction()));
    }

    public void attachTouch(InputProcessor hud) {
        touch = new MageTouchInput(Gdx.graphics.getDensity(), Gdx.input::getCurrentEventTime);
        previousInput = Gdx.input.getInputProcessor();
        androidInput = new InputMultiplexer();
        if (previousInput != null) androidInput.addProcessor(previousInput);
        androidInput.addProcessor(hud);
        androidInput.addProcessor(touch);
        Gdx.input.setInputProcessor(androidInput);
    }

    public void resetTouch() {
        if (touch != null) touch.reset();
    }

    public void detachTouch() {
        if (androidInput != null && Gdx.input.getInputProcessor() == androidInput) {
            Gdx.input.setInputProcessor(previousInput);
        }
        resetTouch();
        touch = null;
        androidInput = null;
        previousInput = null;
    }
}
