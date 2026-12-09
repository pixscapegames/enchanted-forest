package games.pixscape.enchantedforest;

/** Active-game-time clock and key edges. Events are consumed in start/emit/end order. */
final class MageActions {
    static final int SPELL = 1, ROTATION = 2, INCANTATION = 4;
    static final float ROTATION_SECONDS = 5f, INCANTATION_SECONDS = 5f;
    static final float ROTATION_START_RATE = .2f, ROTATION_END_RATE = 1.5f;
    int action, started, ended;
    boolean emit;
    float emissionAge;
    float rotationStep, incantationStep;
    double elapsed;
    private final double spellDuration, marker;
    private int previousButtons;
    private boolean emitted, waitForRelease;

    MageActions(float spellDuration, float marker) {
        if (!(marker >= 0 && marker < spellDuration)) throw new IllegalArgumentException("Invalid spell marker");
        this.spellDuration = spellDuration;
        this.marker = marker;
    }

    void update(float delta, int buttons) {
        started = ended = 0;
        emit = false;
        rotationStep = incantationStep = 0;
        int pressed = buttons & ~previousButtons;
        previousButtons = buttons;
        if (waitForRelease) {
            pressed = 0;
            if (buttons == 0) waitForRelease = false;
        }
        if (action == 0 && pressed != 0) {
            action = started = (pressed & SPELL) != 0 ? SPELL : (pressed & ROTATION) != 0 ? ROTATION : INCANTATION;
            elapsed = 0;
            emitted = false;
        }
        if (action == 0) return;
        if (action == ROTATION)
            rotationStep = Math.min(Math.max(0, delta), Math.max(0, ROTATION_SECONDS - (float) elapsed));
        if (action == INCANTATION)
            incantationStep = Math.min(Math.max(0, delta), Math.max(0, INCANTATION_SECONDS - (float) elapsed));
        elapsed += Math.max(0, delta);
        if (action == SPELL && !emitted && elapsed >= marker) {
            emit = emitted = true;
            emissionAge = (float) (elapsed - marker);
        }
        if (elapsed >= (action == SPELL ? spellDuration : action == ROTATION ? ROTATION_SECONDS : INCANTATION_SECONDS)) {
            ended = action;
            action = 0;
        }
    }

    void suspend() { waitForRelease = true; }
    static float rotationTime(float elapsed) {
        float t = Math.max(0, Math.min(ROTATION_SECONDS, elapsed));
        // Integral of a steadily increasing playback rate: no frame-rate-dependent ramp.
        return ROTATION_START_RATE * t
            + (ROTATION_END_RATE - ROTATION_START_RATE) * t * t / (2 * ROTATION_SECONDS);
    }
    void cancel() {
        action = started = ended = 0;
        elapsed = 0;
        emit = false;
        rotationStep = incantationStep = 0;
        waitForRelease = true;
    }
}
