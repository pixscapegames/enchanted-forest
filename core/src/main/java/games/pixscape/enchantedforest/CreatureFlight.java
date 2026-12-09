package games.pixscape.enchantedforest;

import java.util.Random;

/** Tangent circular turns joined to straight legs, with occasional stationary flight. */
final class CreatureFlight {
    static final float MIN_LEG_DISTANCE = 200f;
    static final float MAX_LEG_DISTANCE = 700f;
    static final float BASE_SPEED = 160f;
    static final float SPEED_VARIATION = .12f;
    static final float MAX_TILT = (float) Math.toRadians(30);
    static final float TURN_RATE = (float) Math.toRadians(90);
    static final float TILT_RATE = (float) Math.toRadians(90);
    private static final double TWO_PI = Math.PI * 2;

    private final ForestBounds navigationArea;
    private final Random random;
    private double startX, startY, arcEndX, arcEndY, targetX, targetY;
    private double startHeading, targetHeading, signedRadius, turnElapsed, turnDuration, turnSign;
    private double directionX, directionY, legLength, traveled;
    private int legsUntilHover;
    float x, y, speed, rotationRad, headingRad;
    boolean flip, hovering, turning;
    float hoverRemaining, hoverDuration, lastLegDistance;
    int completedLegs;

    CreatureFlight(ForestBounds area, float x, float y, Random random) {
        // Every leg ends far enough from the edge to fit a complete U-turn at maximum speed.
        // The entire circular arc then stays inside area; the following segment is convex.
        float turnMargin = 2 * BASE_SPEED * (1 + SPEED_VARIATION) / TURN_RATE;
        float width = area.maxX - area.minX - 2 * turnMargin;
        float height = area.maxY - area.minY - 2 * turnMargin;
        if (width <= 0 || height <= 0
            || width * width + height * height < 4 * MIN_LEG_DISTANCE * MIN_LEG_DISTANCE) {
            throw new IllegalStateException("Flight area is too small for smooth turns and 200-pixel legs");
        }
        navigationArea = new ForestBounds(area.minX + turnMargin, area.minY + turnMargin,
            area.maxX - turnMargin, area.maxY - turnMargin);
        this.random = random;
        this.x = Math.max(navigationArea.minX, Math.min(navigationArea.maxX, x));
        this.y = Math.max(navigationArea.minY, Math.min(navigationArea.maxY, y));
        legsUntilHover = 2 + random.nextInt(3);
        planLeg(true);
        rotationRad = desiredTilt();
    }

    void update(float delta) {
        double remaining = delta;
        // Analytic arcs/segments consume the same simulation time at any render cadence.
        while (remaining > 0) {
            if (hovering) {
                double step = Math.min(remaining, hoverRemaining);
                remaining -= step;
                hoverRemaining -= (float) step;
                updateVisual((float) step);
                if (hoverRemaining <= 0) {
                    hovering = false;
                    planLeg(false);
                }
            } else if (turning) {
                double step = Math.min(remaining, Math.max(0, turnDuration - turnElapsed));
                remaining -= step;
                turnElapsed += step;
                double heading = startHeading + turnSign * TURN_RATE * turnElapsed;
                x = (float) (startX + signedRadius * (Math.sin(heading) - Math.sin(startHeading)));
                y = (float) (startY - signedRadius * (Math.cos(heading) - Math.cos(startHeading)));
                headingRad = (float) wrap(heading);
                updateVisual((float) step);
                if (turnElapsed >= turnDuration) {
                    turning = false;
                    x = (float) arcEndX;
                    y = (float) arcEndY;
                    headingRad = (float) wrap(targetHeading);
                }
            } else {
                double timeToTarget = Math.max(0, legLength - traveled) / speed;
                double step = Math.min(remaining, timeToTarget);
                remaining -= step;
                traveled += speed * step;
                x = (float) (arcEndX + directionX * traveled);
                y = (float) (arcEndY + directionY * traveled);
                updateVisual((float) step);
                if (step >= timeToTarget) {
                    x = (float) targetX;
                    y = (float) targetY;
                    lastLegDistance = (float) legLength;
                    completedLegs++;
                    if (--legsUntilHover == 0) {
                        hovering = true;
                        hoverDuration = hoverRemaining = 2f + random.nextFloat();
                        legsUntilHover = 2 + random.nextInt(3);
                    } else {
                        planLeg(false);
                    }
                }
            }
        }
    }

    private void planLeg(boolean first) {
        startX = x;
        startY = y;
        startHeading = headingRad;
        speed = BASE_SPEED * (1 - SPEED_VARIATION + random.nextFloat() * 2 * SPEED_VARIATION);
        traveled = turnElapsed = 0;
        boolean found = false;
        for (int attempt = 0; attempt < 64; attempt++) {
            double angle = random.nextDouble() * TWO_PI - Math.PI;
            double distance = MIN_LEG_DISTANCE + random.nextFloat() * (MAX_LEG_DISTANCE - MIN_LEG_DISTANCE);
            if (tryRoute(first, angle, distance)) {
                found = true;
                break;
            }
        }
        if (!found) {
            // Bounded deterministic search also handles unlucky random choices near corners.
            for (int candidate = 0; candidate < 128 && !found; candidate++) {
                double angle = candidate * TWO_PI / 128 - Math.PI;
                for (int length = 0; length < 3 && !found; length++) {
                    double distance = MIN_LEG_DISTANCE + length * (MAX_LEG_DISTANCE - MIN_LEG_DISTANCE) / 2;
                    found = tryRoute(first, angle, distance);
                }
            }
        }
        if (!found) throw new IllegalStateException("Cannot plan an interior flight turn followed by 200 pixels");
        turning = !first && turnDuration > 0;
        // Only the initial heading is assigned immediately. Every later one is reached along an arc.
        if (first) {
            headingRad = (float) wrap(targetHeading);
            flip = Math.cos(headingRad) < 0;
        }
    }

    private boolean tryRoute(boolean first, double angle, double distance) {
        double heading = first ? angle : startHeading + angle;
        double radius = first || Math.abs(angle) < 1e-8 ? 0 : speed / (Math.signum(angle) * TURN_RATE);
        double endX = startX + radius * (Math.sin(heading) - Math.sin(startHeading));
        double endY = startY - radius * (Math.cos(heading) - Math.cos(startHeading));
        double vx = Math.cos(heading), vy = Math.sin(heading);
        double destinationX = endX + vx * distance, destinationY = endY + vy * distance;
        if (destinationX < navigationArea.minX || destinationX > navigationArea.maxX
            || destinationY < navigationArea.minY || destinationY > navigationArea.maxY) return false;
        arcEndX = endX;
        arcEndY = endY;
        targetX = destinationX;
        targetY = destinationY;
        targetHeading = heading;
        directionX = vx;
        directionY = vy;
        signedRadius = radius;
        turnSign = Math.signum(angle);
        turnDuration = first || radius == 0 ? 0 : Math.abs(angle) / TURN_RATE;
        legLength = distance;
        return true;
    }

    private float desiredTilt() {
        // Smooth through vertical flight: level around the horizontal flip, bank on diagonals.
        return hovering ? 0 : MAX_TILT * (float) Math.sin(2 * headingRad);
    }

    private void updateVisual(float delta) {
        if (!hovering) {
            double horizontal = Math.cos(headingRad);
            if (Math.abs(horizontal) > 1e-6) flip = horizontal < 0;
        }
        float difference = desiredTilt() - rotationRad;
        float maximum = TILT_RATE * delta;
        rotationRad += Math.max(-maximum, Math.min(maximum, difference));
    }

    private static double wrap(double angle) {
        if (angle > Math.PI) angle -= TWO_PI;
        if (angle < -Math.PI) angle += TWO_PI;
        return angle;
    }
}
