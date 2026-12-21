package games.pixscape.enchantedforest.forest.mage;

import static games.pixscape.enchantedforest.forest.mage.MageLocomotion.*;

/** Dependency-free checks, executable through :core:locomotionTest. */
public final class MageLocomotionTest {
    private static int assertions;

    private static void checkTerrainPrecision() {
        checkSpacing(0f);
        checkSpacing(Float.MIN_VALUE);
        checkSpacing(Float.MAX_VALUE);
        checkSpacing(16 * 512f); // Loaded ground size in scene 5.
        for (int exponent = -149; exponent <= 127; exponent++) {
            float power = Math.scalb(1f, exponent);
            checkSpacing(Math.nextDown(power));
            checkSpacing(power);
            checkSpacing(Math.nextUp(power));
        }
    }

    private static void checkSpacing(float extent) {
        check(MagePose.floatUlp(extent) == Math.ulp(extent), "float spacing at " + extent);
    }

    public static void main(String[] args) {
        checkTerrainPrecision();
        MageIntent input = new MageIntent();
        MageLocomotion m = fresh();
        check(m.clip == Clip.IDLE && !m.flip, "initial idle right");
        m.update(input.set(LEFT, 0), .1f);
        check(m.clip == Clip.WALK && m.flip && m.dx == -1, "walk left");
        int revision = m.revision;
        m.update(input.set(RIGHT, 0), .1f);
        check(m.revision == revision && !m.flip, "simple flip preserves playback phase");
        m.update(input.set(0, 0), .1f);
        check(m.clip == Clip.IDLE && m.dx == 0, "stop right");
        m.update(input.set(RIGHT, 0), .1f);
        check(m.state == State.WALK, "restart without pivot");

        for (int horizontal : new int[]{RIGHT, LEFT}) {
            for (int vertical : new int[]{UP, DOWN}) {
                m = fresh();
                m.update(input.set(horizontal, 0), 0);
                m.update(input.set(0, 0), 0);
                m.update(input.set(vertical, 0), .01f);
                check(m.state == State.PIVOT && !m.reverse && m.flip == (horizontal == LEFT), "forward pivot from idle");
                close(m.dy, vertical == UP ? 1 : -1, "idle start moves along requested direction");
                check(m.clip == (vertical == UP ? Clip.ROT_UP : Clip.ROT_DOWN), "correct pivot asset");
                revision = m.revision;
                m.update(input.set(vertical, 0), .05f);
                check(m.revision == revision && m.pivotTime > 0, "held target does not restart");
                m.update(input.set(vertical, 0), 1f);
                check(m.state == State.WALK && !m.flip, "pivot completes, canonical vertical flip");
                m.update(input.set(horizontal, 0), .01f);
                check(m.state == State.PIVOT && m.reverse && m.flip == (horizontal == LEFT), "reverse pivot");
                m.update(input.set(horizontal, 0), 1f);
                check(m.clip == Clip.WALK && m.flip == (horizontal == LEFT), "reverse finishes horizontally");
            }
        }

        m = fresh();
        m.update(input.set(UP, 0), .1f);
        m.update(input.set(0, 0), .1f);
        check(m.clip == Clip.IDLE_UP && m.dx == 0 && m.dy == 0, "stop cancels pivot");
        m.update(input.set(0, 0), 5f);
        check(m.clip == Clip.IDLE_UP, "no ghost walk after cancelled completion");
        m.update(input.set(UP, 0), .1f);
        check(m.clip == Clip.WALK_UP, "restart vertical directly");
        m.update(input.set(LEFT, 0), .1f);
        m.update(input.set(DOWN, 0), .1f);
        check(m.clip == Clip.WALK_DOWN && !m.flip, "interrupt reverse pivot directly");
        m.update(input.set(RIGHT, 0), .1f);
        check(m.state == State.PIVOT, "future transitions remain available");

        m = fresh();
        m.update(input.set(RIGHT | UP, 0), .1f);
        check(m.facing == RIGHT, "simultaneous input retains active facing");
        close(m.dx * m.dx + m.dy * m.dy, 1f, "unit diagonal");
        m.update(input.set(RIGHT, 0), .1f);
        m.update(input.set(RIGHT | UP, 0), .1f);
        check(m.facing == UP && m.dx > 0 && m.dy > 0, "newest direction wins without removing axis");
        m.update(input.set(RIGHT | UP, 0), .1f);
        check(m.facing == UP, "diagonal priority stays stable");
        m.update(input.set(RIGHT, 0), .1f);
        check(m.facing == RIGHT && m.dy == 0, "remaining direction takes over");
        m = fresh();
        m.update(input.set(LEFT | DOWN, 0), .1f);
        check(m.facing == DOWN, "simultaneous fallback is vertical");
        m.update(input.set(LEFT | RIGHT | UP, 0), .1f);
        check(m.dx == 0 && m.dy == 1, "opposed horizontal keys retain vertical");
        m.update(input.set(LEFT | UP, 0), .1f);
        check(m.facing == UP, "releasing Right does not press the already held Left");
        m.update(input.set(LEFT | RIGHT | UP | DOWN, 0), .1f);
        check(m.state == State.IDLE && m.dx == 0 && m.dy == 0, "both axes cancel");
        m.suspend();
        m.update(input.set(RIGHT, 0), 2f);
        check(m.dx == 0, "focus recovery waits for release");
        m.update(input.set(0, 0), .1f);
        m.update(input.set(RIGHT, 0), .1f);
        check(m.dx == 1, "fresh press after focus works");

        for (int hz : new int[]{30, 60, 120, 144}) {
            m = fresh();
            float distance = 0;
            for (int i = 0; i < hz; i++) {
                m.update(input.set(RIGHT | UP, 0), 1f / hz);
                distance += (float) Math.sqrt(m.dx * m.dx + m.dy * m.dy) / hz;
            }
            close(distance, 1f, "frame-rate independent displacement at " + hz);
            m = fresh();
            m.update(input.set(UP, 0), 0);
            for (int i = 0; i < hz; i++) m.update(input.set(UP, 0), 1f / hz);
            check(m.state == State.WALK && !m.flip, "pivot completes at " + hz);
        }
        curvedTurns();
        pivotBoundaries();
        integratedQuarterTurns();
        integratedRetarget();
        interruptedTravel();
        System.out.println("Mage locomotion: " + assertions + " assertions passed");
    }

    private static void curvedTurns() {
        MageIntent input = new MageIntent();
        for (int horizontal : new int[]{RIGHT, LEFT}) {
            for (int vertical : new int[]{UP, DOWN}) {
                float duration = vertical == UP ? .4f : .7f;
                int sx = horizontal == RIGHT ? 1 : -1;
                int sy = vertical == UP ? 1 : -1;
                for (boolean reverse : new boolean[]{false, true}) {
                    MageLocomotion m = fresh();
                    int source = reverse ? vertical : horizontal;
                    int target = reverse ? horizontal : vertical;
                    m.update(input.set(source, 0), 1f); // Establish steady walking before turning.
                    m.update(input.set(target, 0), duration / 4);
                    check(m.state == State.PIVOT, "turn is synchronized with pivot");
                    check(m.dx * sx > 0 && m.dy * sy > 0, "turn travels diagonally in the correct quadrant");
                    check(reverse ? Math.abs(m.dy) > Math.abs(m.dx) : Math.abs(m.dx) > Math.abs(m.dy),
                        "early turn is closer to previous heading");
                    m.update(input.set(target, 0), duration / 4);
                    close(Math.abs(m.dx), (float) Math.sqrt(.5), "half-turn horizontal component");
                    close(Math.abs(m.dy), (float) Math.sqrt(.5), "half-turn vertical component");
                    close(m.dx * m.dx + m.dy * m.dy, 1, "turn keeps full walking speed");
                    m.update(input.set(target, 0), duration / 4);
                    check(reverse ? Math.abs(m.dx) > Math.abs(m.dy) : Math.abs(m.dy) > Math.abs(m.dx),
                        "late turn approaches requested heading");
                    m.update(input.set(target, 0), duration / 4 + .00001f);
                    check(m.state == State.WALK, "turn finishes with animation");
                    close(m.dx, reverse ? sx : 0, "final horizontal direction");
                    close(m.dy, reverse ? 0 : sy, "final vertical direction");
                }
            }
        }

        MageLocomotion m = fresh();
        m.update(input.set(DOWN, 0), 1f);
        m.update(input.set(RIGHT, 0), .1f);
        m.update(input.set(0, 0), .1f);
        check(m.dx == 0 && m.dy == 0 && m.clip == Clip.IDLE, "release immediately stops curved travel");
        m.update(input.set(DOWN, 0), 1f);
        m.update(input.set(RIGHT, 0), .1f);
        m.update(input.set(LEFT, 0), .1f);
        check(m.dx == -1 && m.dy == 0 && m.state == State.WALK, "interruption cancels curved travel");

        m = fresh();
        m.update(input.set(RIGHT | DOWN, 0), 1f);
        m.update(input.set(DOWN, 0), .1f);
        check(m.dx > 0 && m.dy < 0 && Math.abs(m.dy) > Math.abs(m.dx), "turn starts from actual diagonal heading");
        m = fresh();
        m.update(input.set(RIGHT, 0), 1f);
        m.update(input.set(RIGHT | UP, 0), .1f);
        float beforeX = m.dx, beforeY = m.dy;
        m.update(input.set(UP, 0), 0);
        close(m.dx, beforeX, "axis release keeps tangent X continuous");
        close(m.dy, beforeY, "axis release keeps tangent Y continuous");
        m.update(input.set(UP, 0), .3f);
        close(m.dx, 0, "retarget reaches vertical by pivot end");
        close(m.dy, 1, "retarget reaches requested direction");

        for (int hz : new int[]{30, 60, 120, 144}) {
            m = fresh();
            m.update(input.set(DOWN, 0), 1f);
            for (int frame = 0; frame < hz; frame++) {
                m.update(input.set(RIGHT, 0), 1f / hz);
                close(m.dx * m.dx + m.dy * m.dy, 1, "constant turn speed at " + hz);
                double progress = Math.min((frame + 1.0) / hz / .7, 1);
                close(m.dx, (float) Math.sin(progress * Math.PI / 2), "time-based horizontal turn at " + hz);
                close(m.dy, (float) -Math.cos(progress * Math.PI / 2), "time-based vertical turn at " + hz);
            }
        }
    }

    private static void pivotBoundaries() {
        MageLocomotion m = fresh();
        MageIntent input = new MageIntent();
        m.update(input.set(LEFT, 0), .1f);
        m.update(input.set(DOWN, 0), 0);
        check(m.state == State.PIVOT && m.facing == DOWN && m.flip && m.pivotTime == 0,
            "zero time selects the next pose without advancing the pivot");
        close(m.dx, -1, "zero-time pivot keeps the incoming heading");
        m.update(input, .35f);
        check(m.dx < 0 && m.dy < 0, "left to down takes the short arc across the angle boundary");
        m.update(input, .35f);
        check(m.state == State.WALK && m.pivotTime == 0 && m.dy == -1 && m.dx == 0,
            "exact duration restores the requested unit vector");

        m.update(input.set(LEFT, 0), .07f);
        m.update(input.set(UP, 0), .03f);
        check(m.state == State.WALK && m.facing == UP && m.dy == 1, "new facing interrupts a pivot");
        m.update(input.set(RIGHT, 0), .02f);
        check(m.state == State.PIVOT && m.reverse && m.clip == Clip.ROT_UP,
            "the next input can pivot again without inheriting the cancelled arc");
        m.update(input, .5f);
        check(m.state == State.WALK && m.dx == 1 && m.dy == 0, "large step finishes the new pivot");

        m.update(input.set(RIGHT | UP, 0), .1f);
        int revision = m.revision;
        m.update(input.set(UP, 0), .15f);
        check(m.state == State.PIVOT && m.revision == revision, "retargeting keeps the original clip");
        close(m.pivotTime, .25f, "retargeting keeps elapsed clip time");
        // A quarter of 45 degrees, then half the remaining arc to 90 degrees.
        close(m.dx, (float) Math.cos(Math.toRadians(50.625)), "retarget uses the incoming tangent");
        m.update(input, .15f);
        check(m.state == State.WALK && m.facing == UP, "retarget ends on the original deadline");
    }

    private static void integratedQuarterTurns() {
        // Event times are exact multiples of 1/720 s at all four rates.
        int[][] schedules = {{24}, {12}, {6}, {5}, {0, 7, 42, 3, 11, 57, 1}, {720}};
        for (int horizontal : new int[]{RIGHT, LEFT}) {
            for (int vertical : new int[]{UP, DOWN}) {
                for (boolean reverse : new boolean[]{false, true}) {
                    for (int[] schedule : schedules) {
                        checkQuarterTurn(horizontal, vertical, reverse, schedule);
                    }
                }
            }
        }
    }

    private static void checkQuarterTurn(int horizontal, int vertical, boolean reverse, int[] schedule) {
        MageLocomotion m = new MageLocomotion(8f / 12, 8f / 12);
        MageIntent input = new MageIntent();
        m.update(input.set(reverse ? vertical : horizontal, 0), 1);
        input.set(reverse ? horizontal : vertical, 0);

        // Independent circle centre and radius for an eight-frame clip at twice normal speed.
        double omega = 1.5 * Math.PI;
        double radius = 480 / omega;
        double x = 0, y = 0;
        int ticks = 0;
        for (int i = 0; ticks < 720; i++) {
            int step = Math.min(schedule[i % schedule.length], 720 - ticks);
            ticks += step;
            m.update(input, 2f * step / 720);
            x += m.moveX;
            y += m.moveY;
            double time = ticks / 720.0;
            double angle = Math.min(Math.PI / 2, omega * time);
            double forward = radius * Math.sin(angle);
            double side = radius * (1 - Math.cos(angle)) + 480 * Math.max(0, time - 1.0 / 3);
            double expectedX = (horizontal == RIGHT ? 1 : -1) * (reverse ? side : forward);
            double expectedY = (vertical == UP ? 1 : -1) * (reverse ? forward : side);
            check(Math.hypot(x - expectedX, y - expectedY) < .0001, "integrated position at tick " + ticks);
        }
        check(m.state == State.WALK, "overshoot continues in a straight line");
    }

    private static void integratedRetarget() {
        MageLocomotion m = fresh();
        MageIntent input = new MageIntent();
        m.update(input.set(RIGHT, 0), 0);
        m.update(input.set(RIGHT | UP, 0), .1f);
        float x = m.moveX, y = m.moveY;
        double tangent = Math.PI / 16;
        close(m.dy, (float) Math.sin(tangent), "final tangent differs from the chord");
        m.update(input.set(UP, 0), .4f);
        // Two circles meet at the same tangent. The last .1 s is straight.
        double r1 = 240 * .4 / (Math.PI / 4);
        double r2 = 240 * .3 / (Math.PI / 2 - tangent);
        close(x + m.moveX, (float) (r1 * Math.sin(tangent) + r2 * (1 - Math.sin(tangent))), "retarget X");
        close(y + m.moveY, (float) (r1 * (1 - Math.cos(tangent)) + r2 * Math.cos(tangent) + 24), "retarget Y");
        check(m.dx == 0 && m.dy == 1 && m.state == State.WALK, "retarget exits on the final tangent");
    }

    private static void interruptedTravel() {
        MageLocomotion m = fresh();
        MageIntent input = new MageIntent();
        m.update(input.set(UP, 0), .1f);
        close(m.moveY, 24, "no angular speed from rest");
        m.update(input, 0);
        check(m.moveX == 0 && m.moveY == 0, "zero time clears the preceding step");
        m.update(input.set(LEFT, 0), .2f);
        close(m.moveX, -48, "interruption takes effect at the start of the step");
        m.update(input.set(DOWN, 0), 1e-8f);
        check(Math.abs(m.moveX + 2.4e-6f) < 1e-11f, "a tiny sweep still travels at full speed");
        m.update(input.set(0, 0), .2f);
        check(m.moveX == 0 && m.moveY == 0, "release cancels the rest of the arc");
        m.update(input.set(RIGHT, 0), .1f);
        m.beginAction(LEFT);
        m.observeDuringAction(input);
        m.finishAction(input);
        check(m.dx == 1 && m.moveX == 0 && m.moveY == 0, "action end restores facing without travel");
    }

    private static MageLocomotion fresh() { return new MageLocomotion(.4f, .7f); }
    private static void close(float actual, float expected, String message) {
        check(Math.abs(actual - expected) < .0001f, message + ": " + actual);
    }
    private static void check(boolean value, String message) {
        assertions++;
        if (!value) throw new AssertionError(message);
    }
}
