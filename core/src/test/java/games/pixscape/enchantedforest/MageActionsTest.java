package games.pixscape.enchantedforest;

import static games.pixscape.enchantedforest.MageActions.*;
import static games.pixscape.enchantedforest.MageLocomotion.*;

public final class MageActionsTest {
    private static int assertions;
    public static void main(String[] args) {
        MageActions a = new MageActions(8f / 12, 4f / 12);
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

        MageActions spin = new MageActions(8f / 12, 4f / 12);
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

        MageActions chant = new MageActions(1, .5f);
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

        MageLocomotion m = new MageLocomotion(.5f, .5f);
        m.update(UP, .1f);
        check(m.state == State.PIVOT, "fixture starts in pivot");
        m.beginAction(LEFT);
        m.observeDuringAction(RIGHT);
        m.observeDuringAction(RIGHT | DOWN);
        check(m.facing == LEFT && m.dx == 0 && m.dy == 0, "observing arrows cannot turn or move action");
        m.finishAction(RIGHT | DOWN);
        check(m.state == State.WALK && m.facing == DOWN, "resume newest held arrow, no stale pivot");
        m.beginAction(LEFT);
        m.observeDuringAction(UP);
        m.observeDuringAction(0);
        m.finishAction(0);
        check(m.clip == Clip.IDLE && m.flip, "released arrows restore action-facing idle");
        m.beginAction(LEFT);
        m.observeDuringAction(RIGHT | LEFT);
        m.finishAction(RIGHT | LEFT);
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
