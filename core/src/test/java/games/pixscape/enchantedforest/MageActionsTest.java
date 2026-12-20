package games.pixscape.enchantedforest;

import static games.pixscape.enchantedforest.MageActions.*;
import static games.pixscape.enchantedforest.MageLocomotion.*;

public final class MageActionsTest {
    private static int assertions;
    public static void main(String[] args) {
        MageActions a = new MageActions(8f / 12, 4f / 12, 16f / 24, 11f / 24);
        a.update(0, SPELL | ROTATION);
        check(a.action == SPELL && a.started == SPELL, "simultaneous edges prefer spell");
        a.update(.3f, SPELL | ROTATION);
        check(!a.emit, "no early emission");
        a.update(.04f, SPELL | ROTATION);
        check(a.emit, "marker crossed");
        a.update(.01f, SPELL | ROTATION);
        check(!a.emit, "marker fires once");
        a.update(1, SPELL | ROTATION);
        check(a.ended == SPELL && a.action == 0, "spell ends");
        a.update(2, SPELL | ROTATION);
        check(a.started == 0, "holding never repeats");
        a.update(0, 0);
        a.update(2, SPELL);
        check(a.started == SPELL && a.emit && a.ended == SPELL, "long frame retains emit before end event");
        a.update(0, 0);
        a.update(0, ROTATION);
        a.update(4.99f, ROTATION);
        check(a.action == ROTATION && a.ended == 0, "rotation remains until five seconds");
        a.update(.011f, ROTATION);
        check(a.action == 0 && a.ended == ROTATION, "rotation ends at first update crossing five seconds");
        a.update(4, ROTATION);
        check(a.started == 0, "held Enter cannot restart");
        a.update(0, 0);
        a.update(0, ROTATION);
        a.update(1, SPELL);
        a.update(4, SPELL);
        a.update(.1f, SPELL);
        check(a.started == 0, "press during action is consumed, never queued");
        a.update(0, 0);
        a.update(.1f, SPELL);
        a.cancel();
        a.update(1, 0);
        check(!a.emit && a.action == 0, "cancelled spell never emits later");
        a.update(.5f, ROTATION);
        a.suspend();
        double before = a.elapsed;
        a.update(0, 0);
        check(a.elapsed == before && a.action == ROTATION, "zero active time freezes action");
        a.update(4.5f, 0);
        check(a.ended == ROTATION, "resume continues original window");
        a.suspend();
        a.update(0, SPELL);
        check(a.started == 0, "focus return suppresses held action key");
        a.update(0, 0);
        a.update(0, SPELL);
        check(a.started == SPELL, "release rearms input");

        MageActions spin = new MageActions(8f / 12, 4f / 12, 16f / 24, 11f / 24);
        spin.update(4.9f, ROTATION);
        check(Math.abs(spin.rotationStep - 4.9f) < .001f, "rotation movement uses active time");
        spin.update(1, ROTATION);
        check(Math.abs(spin.rotationStep - .1f) < .001f && spin.ended == ROTATION,
            "last movement interval is capped at five seconds");
        spin.update(1, ROTATION);
        check(spin.rotationStep == 0, "expired rotation cannot keep moving or hitting");
        check(MageActions.rotationTime(.5f) < .5f, "rotation starts slower than authored speed");
        float first = MageActions.rotationTime(1) - MageActions.rotationTime(0);
        float last = MageActions.rotationTime(5) - MageActions.rotationTime(4);
        check(last > first && last > 1, "rotation accelerates smoothly to faster playback");
        check(MageActions.rotationTime(6) == MageActions.rotationTime(5), "animation clock stops at lifetime limit");

        MageActions chant = new MageActions(1, .5f, 16f / 24, 11f / 24);
        chant.update(4.9f, INCANTATION);
        check(chant.action == INCANTATION && !chant.emit && chant.rotationStep == 0,
            "incantation neither emits lightning nor enables rotation contact");
        chant.update(0, INCANTATION);
        check(chant.elapsed < 5 && chant.incantationStep == 0, "pause freezes incantation");
        chant.update(1, INCANTATION);
        check(chant.action == 0 && chant.ended == INCANTATION && Math.abs(chant.incantationStep - .1f) < .001f,
            "only remaining fraction of last frame immobilizes enemies");
        chant.update(1, INCANTATION);
        check(chant.action == 0 && chant.incantationStep == 0, "held Backspace cannot restart spell");
        chant.update(0, 0); chant.update(.1f, INCANTATION);
        check(chant.action == INCANTATION, "release then press rearms incantation");
        chant.cancel();
        check(chant.incantationStep == 0 && chant.action == 0, "interruption releases enemies immediately");

        MageActions staff = new MageActions(1, .5f, 16f / 24, 11f / 24);
        for (int other : new int[]{SPELL, ROTATION, INCANTATION}) {
            staff.update(0, other | STAFF);
            check(staff.started == other, "staff preserves existing button priorities");
            staff.cancel();
            staff.update(0, 0);
        }
        staff.update(10f / 24, STAFF);
        check(staff.started == STAFF && !staff.staffImpact, "wind-up cannot hurt");
        staff.suspend();
        staff.update(0, STAFF);
        check(!staff.staffImpact && staff.elapsed == 10f / 24, "pause freezes staff");
        staff.update(3f / 24, STAFF);
        check(staff.staffImpact && !staff.emit && staff.rotationStep == 0 && staff.incantationStep == 0,
            "skipping over the impact frame produces only melee contact");
        staff.update(2.99f / 24, STAFF);
        check(!staff.staffImpact && staff.action == STAFF, "strike hits once and plays through frame 15");
        staff.update(.02f / 24, STAFF);
        check(staff.ended == STAFF && !staff.staffImpact, "staff ends at 16 frames");
        staff.update(1, STAFF);
        check(staff.started == 0 && !staff.staffImpact, "held B never repeats");
        staff.update(0, 0);
        staff.update(.4f, STAFF);
        staff.cancel();
        staff.update(1, STAFF);
        check(staff.action == 0 && !staff.staffImpact, "cancel before contact discards strike and held B");
        staff.update(0, 0);
        staff.update(1, STAFF);
        check(staff.started == STAFF && staff.staffImpact && staff.ended == STAFF,
            "a single long frame retains the impact through recovery");
        staff.update(0, 0);
        check(!staff.staffImpact, "impact lasts one update");

        MageIntent input = new MageIntent();
        MageLocomotion m = new MageLocomotion(.5f, .5f);
        m.update(input.set(UP, 0), .1f);
        check(m.state == State.PIVOT, "fixture starts in pivot");
        m.beginAction(LEFT);
        m.observeDuringAction(input.set(RIGHT, 0));
        m.observeDuringAction(input.set(RIGHT | DOWN, 0));
        check(m.facing == LEFT && m.dx == 0 && m.dy == 0, "observing arrows cannot turn or move action");
        m.finishAction(input.set(RIGHT | DOWN, 0));
        check(m.state == State.WALK && m.facing == DOWN, "resume newest held arrow, no stale pivot");
        m.beginAction(LEFT);
        m.observeDuringAction(input.set(UP, 0));
        m.observeDuringAction(input.set(0, 0));
        m.finishAction(input.set(0, 0));
        check(m.clip == Clip.IDLE && m.flip, "released arrows restore action-facing idle");
        m.beginAction(LEFT);
        m.observeDuringAction(input.set(RIGHT | LEFT, 0));
        m.finishAction(input.set(RIGHT | LEFT, 0));
        check(m.facing == LEFT && m.state == State.IDLE, "opposed arrows preserve action orientation");
        MageHit hit = new MageHit(8f / 12);
        check(hit.start(3, 4), "first impact starts hurt");
        check(!hit.start(-1, 0), "hurt cannot be restarted by another impact");
        hit.update(0);
        check(hit.elapsed == 0 && hit.dx == 0 && hit.dy == 0, "pause freezes knockback");
        float movedX = 0, movedY = 0;
        for (int i = 0; i < 30; i++) {
            hit.update(.01f); movedX += hit.dx; movedY += hit.dy;
        }
        check(Math.abs(movedX - 48) < .001f && Math.abs(movedY - 64) < .001f,
            "diagonal recoil travels 80 pixels independent of direction");
        check(hit.active, "hurt lasts longer than short recoil");
        hit.update(.37f);
        check(!hit.active && hit.dx == 0 && hit.dy == 0, "full hurt finishes without extra displacement");
        hit.start(-1, 0); hit.update(2);
        check(hit.dx == -80 && hit.dy == 0 && !hit.active, "large delta preserves exact recoil distance");
        hit.start(1, 0); hit.cancel(); hit.update(1);
        check(!hit.active && hit.dx == 0, "cancelled recoil never moves later");

        System.out.println("MageActionsTest: " + assertions + " assertions passed");
    }
    private static void check(boolean ok, String message) {
        assertions++;
        if (!ok) throw new AssertionError(message);
    }
}
