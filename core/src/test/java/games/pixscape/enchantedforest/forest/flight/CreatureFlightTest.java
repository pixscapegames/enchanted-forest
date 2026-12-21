package games.pixscape.enchantedforest.forest.flight;

import games.pixscape.enchantedforest.forest.terrain.ForestBounds;
import games.pixscape.enchantedforest.forest.terrain.ForestBoundsTest;

import java.util.Random;

import static games.pixscape.enchantedforest.forest.flight.CreatureFlight.Phase.*;

/** Deterministic flight checks without a renderer or a testing framework. */
public final class CreatureFlightTest {
    private static int assertions;
    private static final float MAX_SPEED = FlightPath.BASE_SPEED * (1 + FlightPath.SPEED_VARIATION);
    // Float poses round at both ends of a step. Allow two ulps per axis and for bank.
    private static final double POSITION_EPSILON = 4 * Math.ulp(1800f);
    private static final double TILT_EPSILON = 2 * Math.ulp(CreatureFlight.MAX_TILT);
    private static final double HEADING_EPSILON = 4 * Math.ulp((float) Math.PI);

    public static void main(String[] args) {
        checkPhaseBoundaries();
        checkRandomDrawOrder();
        checkBoundaryStarts();
        checkNarrowTerrain();
        ForestBounds area = new ForestBounds(-1800, -1800, 1800, 800);
        boolean sawLeft = false, sawRight = false, sawHover = false, sawSpeedChange = false;
        boolean sawCurvedTravel = false;
        for (int seed = 0; seed < 6; seed++) {
            CreatureFlight f = new CreatureFlight(area, seed % 2 == 0 ? area.minX() : area.maxX(),
                seed % 3 == 0 ? area.minY() : area.maxY(), new Random(seed));
            float previousSpeed = f.speed();
            for (int i = 0; i < 2000; i++) {
                float x = f.x, y = f.y, rotation = f.rotationRad, heading = f.headingRad;
                int legs = f.completedLegs;
                CreatureFlight.Phase previousPhase = f.phase;
                double hoverTime = f.phaseRemaining;
                f.update(.1f);
                check(f.x >= area.minX() - .001f && f.x <= area.maxX() + .001f
                    && f.y >= area.minY() - .001f && f.y <= area.maxY() + .001f, "position inside background");
                check(Math.abs(f.rotationRad) <= CreatureFlight.MAX_TILT, "tilt at most 30 degrees");
                check(Math.abs(angleDifference(f.headingRad, heading)) <= FlightPath.TURN_RATE * .1f + .0001f,
                    "heading changes gradually, including around corners and hover boundaries");
                check(Math.abs(f.rotationRad - rotation) <= CreatureFlight.TILT_RATE * .1f + .0001f,
                    "sprite bank never snaps, including when its horizontal flip changes");
                check(f.speed() >= FlightPath.BASE_SPEED * (1 - FlightPath.SPEED_VARIATION)
                    && f.speed() <= MAX_SPEED + .001f,
                    "slight speed variation only");
                if (f.completedLegs != legs) {
                    check(f.lastLegDistance > 0 && f.lastLegDistance <= FlightPath.MAX_LEG_DISTANCE,
                        "positive bounded travel between turns");
                } else if (previousPhase == STRAIGHT && f.phase == STRAIGHT) {
                    check(Math.abs(angleDifference(f.headingRad, heading)) < .0001f, "heading stays fixed on straight portions");
                }
                if (f.phase != HOVER && Math.abs(Math.cos(f.headingRad)) > .0001) {
                    check(f.flip == (Math.cos(f.headingRad) < 0), "flip follows actual instantaneous flight direction");
                }
                if (previousPhase == TURN && f.phase == TURN) {
                    double cross = Math.cos(heading) * (f.y - y) - Math.sin(heading) * (f.x - x);
                    sawCurvedTravel |= Math.abs(cross) > .01;
                }
                if (previousPhase == HOVER && hoverTime > .1f) check(f.x == x && f.y == y, "hover is stationary");
                if (f.phase == HOVER) {
                    sawHover = true;
                    check(f.phaseDuration >= 2 && f.phaseDuration <= 3, "hover lasts 2 to 3 seconds");
                }
                sawLeft |= f.flip;
                sawRight |= !f.flip;
                sawSpeedChange |= f.speed() != previousSpeed;
                previousSpeed = f.speed();
            }
            float x = f.x, y = f.y;
            double hoverTime = f.phaseRemaining;
            f.update(0);
            check(f.x == x && f.y == y && f.phaseRemaining == hoverTime, "pause freezes movement and hover timer");
        }
        check(sawLeft && sawRight && sawHover && sawSpeedChange, "wandering covers both facings, pauses and variable speeds");
        check(sawCurvedTravel, "turns curve the actual trajectory, not only the sprite");

        for (int hz : new int[]{30, 60, 120, 144, 0}) compareCadence(area, hz);
        checkTiltAcrossAxes();

        for (int seed = 0; seed < 8; seed++) simulate(area, area.maxX(), area.maxY(), new Random(seed));
        System.out.println("Creature flight: " + assertions + " assertions passed");
    }

    private static void checkBoundaryStarts() {
        ForestBounds area = new ForestBounds(-600, -450, 600, 450);
        // The circle fits here, but the requested eastbound segment does not.
        Random east = new Random(0) {
            @Override public double nextDouble() { return .5; }
            @Override public float nextFloat() { return .5f; }
        };
        CreatureFlight turn = new CreatureFlight(area, 480, 0, east);
        check(turn.x == 480 && turn.y == 0 && turn.headingRad == 0 && turn.phase == TURN,
            "redirect a blocked departure without moving the spawn or flipping the heading");
        for (int i = 0; i < 256; i++) {
            checkStep(turn, 1f / 128);
            check(area.contains(turn.x, turn.y), "the entire outward semicircle fits");
        }
        check(turn.phase == STRAIGHT && Math.cos(turn.headingRad) < 0, "return west along the tangent");
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) {
                // Force the first heading outward, including diagonals at every corner.
                double heading = Math.atan2(y, x);
                simulate(area, x * 600, y * 450, initialHeading(heading));
            }
        }
        simulate(area, area.minX(), 0, initialHeading(Math.PI / 2));
        simulate(area, 0, area.maxY(), initialHeading(0));
    }

    private static Random initialHeading(final double heading) {
        return new Random(73) {
            private boolean first = true;
            @Override public double nextDouble() {
                if (!first) return super.nextDouble();
                first = false;
                return heading == Math.PI ? 0 : .5 + heading / (2 * Math.PI);
            }
        };
    }

    private static void checkNarrowTerrain() {
        ForestBounds corridor = new ForestBounds(-170, -800, 170, 800);
        // The controller reserves the circumscribed radius of each scaled sprite.
        for (float radius : new float[]{12, 36, 55}) {
            ForestBounds area = corridor.insetCircle(radius);
            simulate(area, area.minX(), area.minY(), new Random(99));
            simulate(area, area.maxX(), area.maxY(), new Random(100));
        }
        // This strip and seed exhausted the old search even though a turn fits.
        simulate(new ForestBounds(0, 0, 470, 900), 470, 900, new Random(64117));
        ForestBounds small = new ForestBounds(0, 0, 250, 250);
        class CountingRandom extends Random {
            int headings;
            CountingRandom() { super(18); }
            @Override public double nextDouble() {
                headings++;
                return super.nextDouble();
            }
        }
        CountingRandom random = new CountingRandom();
        CreatureFlight tight = new CreatureFlight(small, 0, 250, random);
        tight.update(240);
        check(random.headings == tight.completedLegs + (tight.phase == HOVER ? 0 : 1),
            "one heading draw per plan, even when every leg needs adjusting");
        double span = 250 - 2 * MAX_SPEED / FlightPath.TURN_RATE;
        check(tight.lastLegDistance > 0 && tight.lastLegDistance <= Math.hypot(span, span),
            "a short leg fits within the available diagonal");
        simulate(small, 0, 250, new Random(19));
        for (int hz : new int[]{30, 60, 120, 144, 0}) compareCadence(small, hz);
        ForestBounds diamond = ForestBoundsTest.flightDiamond();
        simulate(diamond, 130, -120, new Random(32));
        simulate(diamond, diamond.maxX(), diamond.maxY(), new Random(34));
        try {
            new CreatureFlight(new ForestBounds(0, 0, 170, 900), 0, 0, new Random(0));
            throw new AssertionError("a full-speed turn cannot fit across this strip");
        } catch (IllegalStateException expected) {
            check(expected.getMessage().contains("radius"), "invalid geometry reported at construction");
        }
    }

    private static void simulate(ForestBounds area, float x, float y, Random random) {
        CreatureFlight f = new CreatureFlight(area, x, y, random);
        check(area.contains(f.x, f.y), "safe takeoff");
        boolean sawTurn = false;
        for (int i = 0; i < 24000; i++) {
            float previousX = f.x, previousY = f.y, speed = f.speed();
            boolean moving = f.phase != HOVER && f.phaseRemaining > 1f / 60;
            checkStep(f, 1f / 60);
            check(area.contains(f.x, f.y), "entire curve and tangent stay inside the terrain");
            if (moving) {
                double distance = Math.hypot(f.x - previousX, f.y - previousY);
                // At 90 degrees/s the arc exceeds its chord by less than .0001 px here.
                check(Math.abs(distance - speed / 60) <= POSITION_EPSILON + .0001, "no stalls or speed jumps");
            }
            sawTurn |= f.phase == TURN;
        }
        check(sawTurn && f.completedLegs > 30, "continued travel across many turns and hovers");
    }

    private static void compareCadence(ForestBounds area, int hz) {
        Random referenceRandom = new Random(42), frameRandom = new Random(42);
        CreatureFlight reference = new CreatureFlight(area, 0, 0, referenceRandom);
        CreatureFlight flight = new CreatureFlight(area, 0, 0, frameRandom);
        // Binary fractions make every group of frames add up to exactly one second.
        // Round absolute frame boundaries instead of accumulating a rounded 1/hz.
        int ticks = 1 << 20;
        int[] variable = {7, 90, 4, 50, 21, 32, 1, 16, 64, 3};
        for (int second = 1; second <= 240; second++) {
            reference.update(1);
            int previous = 0;
            for (int frame = 1; previous < ticks; frame++) {
                int next = hz == 0 ? Math.min(ticks, previous + variable[frame % variable.length] * 1024)
                    : Math.round((float) ticks * frame / hz);
                checkStep(flight, (next - previous) / (float) ticks);
                check(area.contains(flight.x, flight.y), "flight stays in the terrain");
                previous = next;
            }
            compareFlight(reference, flight, hz + " Hz at second " + second);
        }
        CreatureFlight resumed = new CreatureFlight(area, 0, 0, new Random(42));
        resumed.update(240);
        compareFlight(resumed, flight, "single 240-second frame vs " + hz + " Hz");
        check(frameRandom.nextLong() == referenceRandom.nextLong(), "same random stream after 240 seconds");
    }

    private static void checkStep(CreatureFlight flight, float dt) {
        float x = flight.x, y = flight.y, heading = flight.headingRad, tilt = flight.rotationRad;
        flight.update(dt);
        check(Math.hypot(flight.x - x, flight.y - y) <= MAX_SPEED * dt + POSITION_EPSILON,
            "finite, continuous movement");
        check(Math.abs(angleDifference(flight.headingRad, heading)) <= FlightPath.TURN_RATE * dt + HEADING_EPSILON,
            "heading rate at a phase boundary");
        check(Math.abs(flight.rotationRad - tilt) <= CreatureFlight.TILT_RATE * dt + TILT_EPSILON,
            "bank rate at a phase boundary");
        check(Math.abs(flight.rotationRad) <= CreatureFlight.MAX_TILT, "finite, bounded bank");
        check(flight.phaseRemaining > 0 && flight.phaseRemaining <= flight.phaseDuration,
            "each phase must have time left to advance");
    }

    private static void compareFlight(CreatureFlight a, CreatureFlight b, String sample) {
        check(Math.hypot(a.x - b.x, a.y - b.y) <= POSITION_EPSILON, "position " + sample);
        check(Math.abs(angleDifference(a.headingRad, b.headingRad)) <= HEADING_EPSILON, "heading " + sample);
        check(Math.abs(a.rotationRad - b.rotationRad) <= TILT_EPSILON, "bank " + sample);
        check(a.flip == b.flip && a.phase == b.phase, "phase and facing " + sample);
        check(a.completedLegs == b.completedLegs && a.lastLegDistance == b.lastLegDistance
            && a.speed() == b.speed() && a.phaseDuration == b.phaseDuration, "route decisions " + sample);
        // Double subtraction across dozens of boundaries can drift by a few ulps per phase.
        check(Math.abs(a.phaseRemaining - b.phaseRemaining) < 1e-10, "phase time " + sample);
        if (a.phase != HOVER) {
            check(Math.abs(a.phaseRemaining * a.speed() - b.phaseRemaining * b.speed()) < 2e-8,
                "remaining arc or segment length " + sample);
        }
    }

    private static void checkTiltAcrossAxes() {
        for (double turn : new double[]{1.5, -1.5}) {
            CreatureFlight flight = scriptedFlight(turn);
            // Cross vertical in both directions, including entry to and exit from a hover.
            for (int i = 0; i < 12 * 4096; i++) checkStep(flight, 1f / 4096);
            CreatureFlight single = scriptedFlight(turn);
            single.update(12);
            compareFlight(single, flight, "long frame across hover and turns");

            CreatureFlight diagonal = scriptedFlight(turn);
            diagonal.update(2.1875f + .5f);
            double peak = Math.copySign(CreatureFlight.MAX_TILT, turn);
            check(Math.abs(diagonal.rotationRad - peak) <= TILT_EPSILON, "full bank on the first diagonal");
            diagonal.update(1 + 2.1875f);
            check(diagonal.phase == HOVER && Math.abs(diagonal.rotationRad + peak) <= TILT_EPSILON,
                "hover starts at the bank reached on the second diagonal");
            diagonal.update(.125f);
            check(Math.abs(Math.abs(diagonal.rotationRad) - (CreatureFlight.MAX_TILT - CreatureFlight.TILT_RATE * .125))
                <= TILT_EPSILON, "hover levels from the entry angle at 90 degrees per second");
        }
    }

    // At 160 px/s, 350 px takes exactly 2.1875 seconds. The first hover follows two legs.
    private static CreatureFlight scriptedFlight(final double turnSeconds) {
        Random script = new Random(0) {
            private boolean first = true;
            private boolean distance;
            @Override public int nextInt(int bound) { return 0; }
            @Override public float nextFloat() {
                if (!distance) return .5f;
                distance = false;
                return .75f;
            }
            @Override public double nextDouble() {
                distance = true;
                if (first) {
                    first = false;
                    return .5;
                }
                return .5 + turnSeconds * FlightPath.TURN_RATE / (2 * Math.PI);
            }
        };
        return new CreatureFlight(new ForestBounds(-5000, -5000, 5000, 5000), 0, 0, script);
    }

    private static void checkRandomDrawOrder() {
        // Two eastbound legs at 160 px/s, followed by a 2.5-second hover.
        StringBuilder draws = new StringBuilder();
        Random random = new Random(0) {
            @Override public int nextInt(int bound) {
                check(bound == 3, "two to four legs between hovers");
                draws.append("count ");
                return 0;
            }
            @Override public float nextFloat() {
                draws.append("float ");
                return .5f;
            }
            @Override public double nextDouble() {
                draws.append("angle ");
                return .5;
            }
        };
        CreatureFlight flight = new CreatureFlight(new ForestBounds(-2000, -2000, 2000, 2000), 0, 0, random);
        String leg = "float angle float ";
        check(draws.toString().equals("count " + leg), "takeoff draws speed, angle and distance once");
        flight.update(7);
        String hover = "count " + leg + leg + "float count ";
        check(flight.phase == HOVER && draws.toString().equals(hover), "hover duration before next leg count");
        flight.update(2);
        check(flight.phase == STRAIGHT && draws.toString().equals(hover + leg), "plan only after the hover");
    }

    private static void checkPhaseBoundaries() {
        CreatureFlight f = scriptedFlight(0);
        f.update(2.1875f);
        check(f.completedLegs == 1 && f.phase == STRAIGHT && f.x == 350, "zero turn starts the next leg immediately");
        f.update(2.1875f);
        check(f.phase == HOVER && f.phaseRemaining == 2.5, "exact start of hover");
        f.update(0);
        check(f.phase == HOVER && f.phaseRemaining == 2.5 && f.x == 700, "zero delta during hover");

        // The last frame compensates for the rounding of 1/60. The sum is exactly 2.5.
        float frame = 1f / 60;
        for (int i = 0; i < 149; i++) f.update(frame);
        float last = (float) (2.5 - 149.0 * frame);
        check(149.0 * frame + last == 2.5, "exact duration");
        f.update(last);
        check(f.phase != HOVER, "hover must finish exactly on time");
        check(f.phaseRemaining == 2.1875, "next leg keeps its entire duration");
        f.update(.125f);
        check(f.x == 720, "all time after hover goes to the next leg");

        f = scriptedFlight(.5);
        f.update(2.1875f);
        check(f.phase == TURN && f.x == 350, "turn begins at the exact end of a leg");
        f.update(.5f);
        check(f.phase == STRAIGHT, "leg begins at the exact end of the turn");
        float x = f.x, y = f.y;
        f = scriptedFlight(.5);
        f.update(2.1875f + .5f - 1f / 256);
        f.update(4f / 256);
        check(Math.abs(Math.hypot(f.x - x, f.y - y) - 160 * 3.0 / 256) < .0001,
            "turn uses 1/256 second and flight uses the remaining 3/256");

        try {
            scriptedFlight(0).update(Float.MAX_VALUE);
            throw new AssertionError("an unrepresentable time budget must not loop forever");
        } catch (IllegalArgumentException expected) {
            // Subtracting a whole leg cannot change such a large double.
        }
    }

    private static double angleDifference(float a, float b) {
        return Math.atan2(Math.sin(a - b), Math.cos(a - b));
    }

    private static void check(boolean value, String message) {
        assertions++;
        if (!value) throw new AssertionError(message);
    }
}
