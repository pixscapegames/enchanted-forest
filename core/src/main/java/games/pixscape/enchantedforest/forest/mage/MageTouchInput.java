package games.pixscape.enchantedforest.forest.mage;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputAdapter;

import java.util.function.LongSupplier;

import static games.pixscape.enchantedforest.forest.mage.MageLocomotion.*;

/** One finger steers relative to its starting point or taps to cast. */
final class MageTouchInput extends InputAdapter {
    private static final long TAP_LIMIT = 250_000_000L;
    private static final long DOUBLE_TAP_INTERVAL = 250_000_000L;
    private final LongSupplier eventTime;
    private final float dragRadius2, doubleTapRadius2;
    private int pointer = -1;
    private int startX, startY, tapX, tapY;
    private long downTime, tapTime;
    private boolean tapCandidate, pendingTap, secondTap;
    private int direction, action;
    private boolean movementRead;

    MageTouchInput(float density, LongSupplier eventTime) {
        this.eventTime = eventTime;
        dragRadius2 = square(12 * density);
        doubleTapRadius2 = square(48 * density);
    }

    @Override
    public boolean touchDown(int x, int y, int pointer, int button) {
        if (this.pointer != -1 || button != Input.Buttons.LEFT) return false;
        this.pointer = pointer;
        startX = x;
        startY = y;
        downTime = eventTime.getAsLong();
        direction = 0;
        movementRead = false;
        tapCandidate = true;
        secondTap = pendingTap && downTime - tapTime <= DOUBLE_TAP_INTERVAL
            && square(x - tapX) + square(y - tapY) <= doubleTapRadius2;
        if (pendingTap && !secondTap) confirmSingleTap();
        return true;
    }

    @Override
    public boolean touchDragged(int x, int y, int pointer) {
        if (pointer != this.pointer) return false;
        int dx = x - startX, dy = startY - y;
        direction = 0;
        if (square(dx) + square(dy) >= dragRadius2) {
            tapCandidate = false;
            // Eight equal sectors, with a boundary at tan(22.5 degrees).
            if (Math.abs(dx) > Math.abs(dy) * .414214f) direction |= dx > 0 ? RIGHT : LEFT;
            if (Math.abs(dy) > Math.abs(dx) * .414214f) direction |= dy > 0 ? UP : DOWN;
        }
        return true;
    }

    @Override
    public boolean touchUp(int x, int y, int pointer, int button) {
        if (!touchDragged(x, y, pointer)) return false;
        this.pointer = -1;
        if (movementRead) direction = 0;
        long now = eventTime.getAsLong();
        if (tapCandidate && now - downTime <= TAP_LIMIT) {
            if (secondTap) {
                pendingTap = false;
                action = MageActions.INCANTATION;
            } else if (action == 0) {
                pendingTap = true;
                tapTime = now;
                tapX = startX;
                tapY = startY;
            }
        }
        secondTap = false;
        return true;
    }

    @Override
    public boolean touchCancelled(int x, int y, int pointer, int button) {
        if (pointer != this.pointer) return false;
        reset();
        return true;
    }

    int pollDirection() {
        int result = direction;
        if (direction != 0) movementRead = true;
        // A short swipe can start and finish between two rendered frames.
        if (pointer == -1) direction = 0;
        return result;
    }

    int pollAction(long now, boolean canCast) {
        if (!canCast) {
            // Never queue a tap through a hit or an action. Steering stays live.
            tapCandidate = pendingTap = secondTap = false;
            action = 0;
        }
        // A second press inside the window gets time to finish as a tap.
        if (pendingTap && now - tapTime > DOUBLE_TAP_INTERVAL
            && !(secondTap && tapCandidate && now - downTime <= TAP_LIMIT)) {
            confirmSingleTap();
        }
        int result = action;
        action = 0;
        return result;
    }

    void reset() {
        pointer = -1;
        direction = action = 0;
        tapCandidate = pendingTap = secondTap = false;
    }

    private void confirmSingleTap() {
        pendingTap = false;
        action = MageActions.SPELL;
    }

    private static float square(float value) { return value * value; }
}
