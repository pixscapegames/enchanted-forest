package games.pixscape.enchantedforest;

import static games.pixscape.enchantedforest.MageLocomotion.*;

/** Dependency-free checks, executable through :core:locomotionTest. */
public final class MageLocomotionTest {
    private static int assertions;

    public static void main(String[] args) {
        MageLocomotion m = fresh();
        check(m.clip == Clip.IDLE && !m.flip, "initial idle right");
        m.update(LEFT, .1f);
        check(m.clip == Clip.WALK && m.flip && m.dx == -1, "walk left");
        int revision = m.revision;
        m.update(RIGHT, .1f);
        check(m.revision == revision && !m.flip, "simple flip preserves playback phase");
        m.update(0, .1f);
        check(m.clip == Clip.IDLE && m.dx == 0, "stop right");
        m.update(RIGHT, .1f);
        check(m.state == State.WALK, "restart without pivot");

        for (int horizontal : new int[]{RIGHT, LEFT}) {
            for (int vertical : new int[]{UP, DOWN}) {
                m = fresh();
                m.update(horizontal, 0);
                m.update(0, 0);
                m.update(vertical, .01f);
                check(m.state == State.PIVOT && !m.reverse && m.flip == (horizontal == LEFT), "forward pivot from idle");
                close(m.dy, vertical == UP ? 1 : -1, "idle start moves along requested direction");
                check(m.clip == (vertical == UP ? Clip.ROT_UP : Clip.ROT_DOWN), "correct pivot asset");
                revision = m.revision;
                m.update(vertical, .05f);
                check(m.revision == revision && m.pivotTime > 0, "held target does not restart");
                m.update(vertical, 1f);
                check(m.state == State.WALK && !m.flip, "pivot completes, canonical vertical flip");
                m.update(horizontal, .01f);
                check(m.state == State.PIVOT && m.reverse && m.flip == (horizontal == LEFT), "reverse pivot");
                m.update(horizontal, 1f);
                check(m.clip == Clip.WALK && m.flip == (horizontal == LEFT), "reverse finishes horizontally");
            }
        }

        m = fresh();
        m.update(UP, .1f);
        m.update(0, .1f);
        check(m.clip == Clip.IDLE_UP && m.dx == 0 && m.dy == 0, "stop cancels pivot");
        m.update(0, 5f);
        check(m.clip == Clip.IDLE_UP, "no ghost walk after cancelled completion");
        m.update(UP, .1f);
        check(m.clip == Clip.WALK_UP, "restart vertical directly");
        m.update(LEFT, .1f);
        m.update(DOWN, .1f);
        check(m.clip == Clip.WALK_DOWN && !m.flip, "interrupt reverse pivot directly");
        m.update(RIGHT, .1f);
        check(m.state == State.PIVOT, "future transitions remain available");

        m = fresh();
        m.update(RIGHT | UP, .1f);
        check(m.facing == RIGHT, "simultaneous input retains active facing");
        close(m.dx * m.dx + m.dy * m.dy, 1f, "unit diagonal");
        m.update(RIGHT, .1f);
        m.update(RIGHT | UP, .1f);
        check(m.facing == UP && m.dx > 0 && m.dy > 0, "newest direction wins without removing axis");
        m.update(RIGHT | UP, .1f);
        check(m.facing == UP, "diagonal priority stays stable");
        m.update(RIGHT, .1f);
        check(m.facing == RIGHT && m.dy == 0, "remaining direction takes over");
        m = fresh();
        m.update(LEFT | DOWN, .1f);
        check(m.facing == DOWN, "simultaneous fallback is vertical");
        m.update(LEFT | RIGHT | UP, .1f);
        check(m.dx == 0 && m.dy == 1, "opposed horizontal keys retain vertical");
        m.update(LEFT | RIGHT | UP | DOWN, .1f);
        check(m.state == State.IDLE && m.dx == 0 && m.dy == 0, "both axes cancel");
        m.suspend();
        m.update(RIGHT, 2f);
        check(m.dx == 0, "focus recovery waits for release");
        m.update(0, .1f);
        m.update(RIGHT, .1f);
        check(m.dx == 1, "fresh press after focus works");

        for (int hz : new int[]{30, 60, 144}) {
            m = fresh();
            float distance = 0;
            for (int i = 0; i < hz; i++) {
                m.update(RIGHT | UP, 1f / hz);
                distance += (float) Math.sqrt(m.dx * m.dx + m.dy * m.dy) / hz;
            }
            close(distance, 1f, "frame-rate independent displacement at " + hz);
            m = fresh();
            m.update(UP, 0);
            for (int i = 0; i < hz; i++) m.update(UP, 1f / hz);
            check(m.state == State.WALK && !m.flip, "pivot completes at " + hz);
        }
        curvedTurns();
        System.out.println("Mage locomotion: " + assertions + " assertions passed");
    }

    private static void curvedTurns() {
        for (int horizontal : new int[]{RIGHT, LEFT}) {
            for (int vertical : new int[]{UP, DOWN}) {
                float duration = vertical == UP ? .4f : .7f;
                int sx = horizontal == RIGHT ? 1 : -1;
                int sy = vertical == UP ? 1 : -1;
                for (boolean reverse : new boolean[]{false, true}) {
                    MageLocomotion m = fresh();
                    int source = reverse ? vertical : horizontal;
                    int target = reverse ? horizontal : vertical;
                    m.update(source, 1f); // Establish steady walking before turning.
                    m.update(target, duration / 4);
                    check(m.state == State.PIVOT, "turn is synchronized with pivot");
                    check(m.dx * sx > 0 && m.dy * sy > 0, "turn travels diagonally in the correct quadrant");
                    check(reverse ? Math.abs(m.dy) > Math.abs(m.dx) : Math.abs(m.dx) > Math.abs(m.dy),
                        "early turn is closer to previous heading");
                    m.update(target, duration / 4);
                    close(Math.abs(m.dx), (float) Math.sqrt(.5), "half-turn horizontal component");
                    close(Math.abs(m.dy), (float) Math.sqrt(.5), "half-turn vertical component");
                    close(m.dx * m.dx + m.dy * m.dy, 1, "turn keeps full walking speed");
                    m.update(target, duration / 4);
                    check(reverse ? Math.abs(m.dx) > Math.abs(m.dy) : Math.abs(m.dy) > Math.abs(m.dx),
                        "late turn approaches requested heading");
                    m.update(target, duration / 4 + .00001f);
                    check(m.state == State.WALK, "turn finishes with animation");
                    close(m.dx, reverse ? sx : 0, "final horizontal direction");
                    close(m.dy, reverse ? 0 : sy, "final vertical direction");
                }
            }
        }

        MageLocomotion m = fresh();
        m.update(DOWN, 1f);
        m.update(RIGHT, .1f);
        m.update(0, .1f);
        check(m.dx == 0 && m.dy == 0 && m.clip == Clip.IDLE, "release immediately stops curved travel");
        m.update(DOWN, 1f);
        m.update(RIGHT, .1f);
        m.update(LEFT, .1f);
        check(m.dx == -1 && m.dy == 0 && m.state == State.WALK, "interruption cancels curved travel");

        m = fresh();
        m.update(RIGHT | DOWN, 1f);
        m.update(DOWN, .1f);
        check(m.dx > 0 && m.dy < 0 && Math.abs(m.dy) > Math.abs(m.dx), "turn starts from actual diagonal heading");
        m = fresh();
        m.update(RIGHT, 1f);
        m.update(RIGHT | UP, .1f);
        float beforeX = m.dx, beforeY = m.dy;
        m.update(UP, 0);
        close(m.dx, beforeX, "axis release keeps tangent X continuous");
        close(m.dy, beforeY, "axis release keeps tangent Y continuous");
        m.update(UP, .3f);
        close(m.dx, 0, "retarget reaches vertical by pivot end");
        close(m.dy, 1, "retarget reaches requested direction");

        for (int hz : new int[]{30, 60, 144}) {
            m = fresh();
            m.update(DOWN, 1f);
            for (int frame = 0; frame < hz; frame++) {
                m.update(RIGHT, 1f / hz);
                close(m.dx * m.dx + m.dy * m.dy, 1, "constant turn speed at " + hz);
                double progress = Math.min((frame + 1.0) / hz / .7, 1);
                close(m.dx, (float) Math.sin(progress * Math.PI / 2), "time-based horizontal turn at " + hz);
                close(m.dy, (float) -Math.cos(progress * Math.PI / 2), "time-based vertical turn at " + hz);
            }
        }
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
