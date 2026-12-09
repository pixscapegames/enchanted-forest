package games.pixscape.enchantedforest;

import java.util.Random;

/** Deterministic flight checks without a renderer or a testing framework. */
public final class CreatureFlightTest {
    private static int assertions;

    public static void main(String[] args) {
        ForestBounds area = new ForestBounds(-1800, -1800, 1800, 800);
        boolean sawLeft = false, sawRight = false, sawHover = false, sawSpeedChange = false;
        boolean sawCurvedTravel = false;
        for (int seed = 0; seed < 6; seed++) {
            CreatureFlight f = new CreatureFlight(area, seed % 2 == 0 ? area.minX : area.maxX,
                seed % 3 == 0 ? area.minY : area.maxY, new Random(seed));
            float previousSpeed = f.speed;
            for (int i = 0; i < 2000; i++) {
                float x = f.x, y = f.y, rotation = f.rotationRad, heading = f.headingRad;
                int legs = f.completedLegs;
                boolean hovering = f.hovering, turning = f.turning;
                float hoverTime = f.hoverRemaining;
                f.update(.1f);
                check(f.x >= area.minX - .001f && f.x <= area.maxX + .001f
                    && f.y >= area.minY - .001f && f.y <= area.maxY + .001f, "position inside background");
                check(Math.abs(f.rotationRad) <= CreatureFlight.MAX_TILT, "tilt at most 30 degrees");
                check(Math.abs(angleDifference(f.headingRad, heading)) <= CreatureFlight.TURN_RATE * .1f + .0001f,
                    "heading changes gradually, including around corners and hover boundaries");
                check(Math.abs(f.rotationRad - rotation) <= CreatureFlight.TILT_RATE * .1f + .0001f,
                    "sprite bank never snaps, including when its horizontal flip changes");
                check(f.speed >= CreatureFlight.BASE_SPEED * (1 - CreatureFlight.SPEED_VARIATION)
                    && f.speed <= CreatureFlight.BASE_SPEED * (1 + CreatureFlight.SPEED_VARIATION) + .001f,
                    "slight speed variation only");
                if (f.completedLegs != legs) {
                    check(f.lastLegDistance >= 199.999f, "at least 200 pixels before next direction");
                } else if (!hovering && !f.hovering && !turning && !f.turning) {
                    check(Math.abs(angleDifference(f.headingRad, heading)) < .0001f, "heading stays fixed on straight portions");
                }
                if (!turning && f.turning) {
                    check(f.completedLegs > 0 && f.lastLegDistance >= 199.999f, "turn starts only after a 200-pixel straight leg");
                }
                if (!f.hovering && Math.abs(Math.cos(f.headingRad)) > .0001) {
                    check(f.flip == (Math.cos(f.headingRad) < 0), "flip follows actual instantaneous flight direction");
                }
                if (turning && f.turning) {
                    double cross = Math.cos(heading) * (f.y - y) - Math.sin(heading) * (f.x - x);
                    sawCurvedTravel |= Math.abs(cross) > .01;
                }
                if (hovering && hoverTime > .1f) check(f.x == x && f.y == y, "hover is stationary");
                if (f.hovering) {
                    sawHover = true;
                    check(f.hoverDuration >= 2 && f.hoverDuration <= 3, "hover lasts 2 to 3 seconds");
                }
                sawLeft |= f.flip;
                sawRight |= !f.flip;
                sawSpeedChange |= f.speed != previousSpeed;
                previousSpeed = f.speed;
            }
            float x = f.x, y = f.y, hoverTime = f.hoverRemaining;
            f.update(0);
            check(f.x == x && f.y == y && f.hoverRemaining == hoverTime, "pause freezes movement and hover timer");
        }
        check(sawLeft && sawRight && sawHover && sawSpeedChange, "wandering covers both facings, pauses and variable speeds");
        check(sawCurvedTravel, "turns curve the actual trajectory, not only the sprite");

        CreatureFlight reference = new CreatureFlight(area, 0, 0, new Random(42));
        reference.update(60f);
        for (int hz : new int[]{30, 60, 144}) {
            CreatureFlight f = new CreatureFlight(area, 0, 0, new Random(42));
            for (int i = 0; i < 60 * hz; i++) f.update(1f / hz);
            check(Math.abs(f.x - reference.x) < .1f && Math.abs(f.y - reference.y) < .1f,
                "consistent travel across frame rates and large delta at " + hz);
            check(f.completedLegs == reference.completedLegs && f.hovering == reference.hovering,
                "consistent flight/hover transitions at " + hz);
        }

        // Force rejection sampling to fail at a border, exercising the bounded fallback.
        Random outward = new Random(0) {
            @Override public double nextDouble() { return 0; }
            @Override public float nextFloat() { return .5f; }
        };
        CreatureFlight edge = new CreatureFlight(area, area.minX, area.minY, outward);
        edge.update(5);
        check(edge.x > area.minX && edge.y > area.minY, "border fallback travels inward");
        check(edge.lastLegDistance >= 200, "fallback also respects minimum distance");
        // Verify a long simulation cannot accumulate an angular or border discontinuity.
        for (int seed = 0; seed < 8; seed++) {
            CreatureFlight f = new CreatureFlight(area, area.maxX, area.maxY, new Random(seed));
            for (int i = 0; i < 12000; i++) {
                float heading = f.headingRad;
                f.update(1f / 60);
                check(Math.abs(angleDifference(f.headingRad, heading)) <= CreatureFlight.TURN_RATE / 60 + .0001f,
                    "smooth heading at 60 fps over repeated turns");
                check(f.x >= area.minX - .001f && f.x <= area.maxX + .001f
                    && f.y >= area.minY - .001f && f.y <= area.maxY + .001f, "curved path remains inside background");
            }
        }
        System.out.println("Creature flight: " + assertions + " assertions passed");
    }

    private static double angleDifference(float a, float b) {
        return Math.atan2(Math.sin(a - b), Math.cos(a - b));
    }

    private static void check(boolean value, String message) {
        assertions++;
        if (!value) throw new AssertionError(message);
    }
}
