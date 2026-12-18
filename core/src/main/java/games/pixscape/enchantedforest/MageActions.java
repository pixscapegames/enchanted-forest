package games.pixscape.enchantedforest;

/** Active-game-time clock and key edges. Events are consumed in start/emit/end order. */
final class MageActions {
    static final int SPELL = 1, ROTATION = 2, INCANTATION = 4, STAFF = 8;
    static final int STAFF_CONTACT_FRAME = 11; // mage_baton: flash at the tip of the forward thrust.
    static final float ROTATION_SECONDS = 5f, INCANTATION_SECONDS = 5f;
    static final float ROTATION_START_RATE = .2f, ROTATION_END_RATE = 1.5f;
    int action, started, ended;
    boolean emit, staffImpact;
    float emissionAge;
    float rotationStep, incantationStep;
    double elapsed;
    private final float spellDuration, marker, staffDuration, staffMarker;
    private int previousButtons;
    private boolean waitForRelease;

    MageActions(float spellDuration, float marker, float staffDuration, float staffMarker) {
        if (!(marker >= 0 && marker < spellDuration)) throw new IllegalArgumentException("Invalid spell marker");
        if (!(staffMarker > 0 && staffMarker < staffDuration)) throw new IllegalArgumentException("Invalid staff marker");
        this.spellDuration = spellDuration;
        this.marker = marker;
        this.staffDuration = staffDuration;
        this.staffMarker = staffMarker;
    }

    void update(float delta, int buttons) {
        started = ended = 0;
        emit = staffImpact = false;
        rotationStep = incantationStep = 0;
        int pressed = buttons & ~previousButtons;
        previousButtons = buttons;
        if (waitForRelease) {
            pressed = 0;
            if (buttons == 0) waitForRelease = false;
        }
        if (action == 0 && pressed != 0) {
            if ((pressed & SPELL) != 0) action = SPELL;
            else if ((pressed & ROTATION) != 0) action = ROTATION;
            else if ((pressed & INCANTATION) != 0) action = INCANTATION;
            else if ((pressed & STAFF) != 0) action = STAFF;
            started = action;
            elapsed = 0;
        }
        if (action == 0) return;
        if (action == ROTATION)
            rotationStep = Math.min(Math.max(0, delta), Math.max(0, ROTATION_SECONDS - (float) elapsed));
        if (action == INCANTATION)
            incantationStep = Math.min(Math.max(0, delta), Math.max(0, INCANTATION_SECONDS - (float) elapsed));
        double previous = elapsed;
        elapsed += Math.max(0, delta);
        if (action == SPELL && (started == SPELL || previous < marker) && elapsed >= marker) {
            emit = true;
            emissionAge = (float) (elapsed - marker);
        }
        // Match the float seconds passed to the animation facade at frame boundaries.
        staffImpact = action == STAFF && (float) previous < staffMarker && (float) elapsed >= staffMarker;
        double duration = action == SPELL ? spellDuration : action == STAFF ? staffDuration
            : action == ROTATION ? ROTATION_SECONDS : INCANTATION_SECONDS;
        if (elapsed >= duration) {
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
        emit = staffImpact = false;
        rotationStep = incantationStep = 0;
        waitForRelease = true;
    }
}
