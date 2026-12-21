package games.pixscape.enchantedforest.forest.mage;

/** Exclusive player actions, timed in world seconds. Hurt takes priority in MageController. */
final class MageActions {
    // Buttons may be held together. Only one action can own a step.
    static final int SPELL = 1, ROTATION = 2, INCANTATION = 4, STAFF = 8;
    enum Action { NONE, SPELL, ROTATION, INCANTATION, STAFF }

    static final int STAFF_CONTACT_FRAME = 11; // Flash at the tip of the authored thrust.
    private static final float ROTATION_SECONDS = 5f, INCANTATION_SECONDS = 5f;
    private static final float ROTATION_START_RATE = .2f, ROTATION_END_RATE = 1.5f;

    private final float spellDuration, spellRelease, staffDuration, staffContact;
    private int previousButtons;
    private boolean waitForRelease;
    private Action current = Action.NONE;
    double elapsed;

    // Step results survive completion, including a start and end in the same step.
    Action started = Action.NONE, ended = Action.NONE;
    boolean emit, staffImpact;
    float emissionAge;
    float rotationStep, incantationStep;

    MageActions(float spellDuration, float spellRelease, float staffDuration, float staffContact) {
        if (!(spellRelease >= 0 && spellRelease < spellDuration)) throw new IllegalArgumentException("Invalid spell marker");
        if (!(staffContact > 0 && staffContact < staffDuration)) throw new IllegalArgumentException("Invalid staff marker");
        this.spellDuration = spellDuration;
        this.spellRelease = spellRelease;
        this.staffDuration = staffDuration;
        this.staffContact = staffContact;
    }

    Action current() { return current; }

    /** Returns true even on the last step. That step cannot also advance locomotion. */
    boolean update(float worldSeconds, int buttons) {
        clearStep();
        int pressed = consumePresses(buttons);
        if (current == Action.NONE) {
            current = chooseAction(pressed);
            if (current == Action.NONE) return false;
            started = current;
            elapsed = 0;
        }

        float delta = Math.max(0, worldSeconds);
        double previous = elapsed;
        elapsed += delta;
        switch (current) {
            case SPELL:
                if ((started == Action.SPELL || previous < spellRelease) && elapsed >= spellRelease) {
                    emit = true;
                    emissionAge = (float) (elapsed - spellRelease);
                }
                finishAt(spellDuration);
                break;
            case STAFF:
                // The displayed frame uses float seconds, including at the contact boundary.
                staffImpact = (float) previous < staffContact && (float) elapsed >= staffContact;
                finishAt(staffDuration);
                break;
            case ROTATION:
                rotationStep = activeSeconds(previous, delta, ROTATION_SECONDS);
                finishAt(ROTATION_SECONDS);
                break;
            case INCANTATION:
                incantationStep = activeSeconds(previous, delta, INCANTATION_SECONDS);
                finishAt(INCANTATION_SECONDS);
                break;
        }
        return true;
    }

    private int consumePresses(int buttons) {
        // Track held buttons even while busy. A rejected press is never queued.
        int pressed = buttons & ~previousButtons;
        previousButtons = buttons;
        if (!waitForRelease) return pressed;
        if (buttons == 0) waitForRelease = false;
        return 0;
    }

    private static Action chooseAction(int pressed) {
        if ((pressed & SPELL) != 0) return Action.SPELL;
        if ((pressed & ROTATION) != 0) return Action.ROTATION;
        if ((pressed & INCANTATION) != 0) return Action.INCANTATION;
        if ((pressed & STAFF) != 0) return Action.STAFF;
        return Action.NONE;
    }

    private static float activeSeconds(double previous, float delta, float duration) {
        return Math.min(delta, Math.max(0, duration - (float) previous));
    }

    private void finishAt(float duration) {
        if (elapsed >= duration) {
            ended = current;
            current = Action.NONE;
        }
    }

    void suspend() {
        waitForRelease = true;
    }

    void cancel() {
        current = Action.NONE;
        elapsed = 0;
        clearStep();
        waitForRelease = true;
    }

    private void clearStep() {
        started = ended = Action.NONE;
        emit = staffImpact = false;
        rotationStep = incantationStep = 0;
    }

    static float rotationTime(float elapsed) {
        float t = Math.max(0, Math.min(ROTATION_SECONDS, elapsed));
        // Integral of a steadily increasing playback rate.
        return ROTATION_START_RATE * t
            + (ROTATION_END_RATE - ROTATION_START_RATE) * t * t / (2 * ROTATION_SECONDS);
    }
}
