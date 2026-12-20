package games.pixscape.enchantedforest;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;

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
    private static final double HALF_PI = Math.PI / 2;
    // At this angle from an axis, |d(MAX_TILT * sin(2 * heading))/dt| reaches TILT_RATE.
    private static final double TILT_LIMIT_ANGLE = .5 * Math.acos(TILT_RATE / (2.0 * MAX_TILT * TURN_RATE));

    private final ForestBounds navigationArea;
    private final Random random;
    private double startX, startY, arcEndX, arcEndY, targetX, targetY;
    private double startHeading, targetHeading, signedRadius, turnDuration, turnSign;
    private double startSin, startCos, straightTilt;
    private double directionX, directionY, legLength;
    private float initialTilt;
    private int legsUntilHover;
    float x, y, speed, rotationRad, headingRad;
    boolean flip, hovering, turning;
    double phaseDuration, phaseRemaining;
    float lastLegDistance;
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
        navigationArea = area.inset(turnMargin, turnMargin);
        this.random = random;
        Vector2 start = new Vector2();
        navigationArea.clamp(x, y, start);
        this.x = start.x;
        this.y = start.y;
        legsUntilHover = 2 + random.nextInt(3);
        planLeg(true);
    }

    void update(float delta) {
        double remaining = delta;
        while (remaining > 0) {
            double step = Math.min(remaining, phaseRemaining);
            double rest = remaining - step;
            // A tiny tail can round away. Losing an entire phase would stall the loop.
            if (rest == remaining && step == phaseDuration) {
                throw new IllegalArgumentException("Flight delta too large to advance");
            }
            remaining = rest;
            phaseRemaining -= step;
            updatePose(phaseDuration - phaseRemaining);
            if (phaseRemaining == 0) finishPhase();
        }
    }

    private void startPhase(double duration) {
        phaseDuration = phaseRemaining = duration;
        initialTilt = rotationRad;
    }

    private void finishPhase() {
        if (turning) {
            turning = false;
            x = (float) arcEndX;
            y = (float) arcEndY;
            headingRad = (float) wrap(targetHeading);
            startPhase(legLength / speed);
            return;
        }
        if (hovering) {
            hovering = false;
            planLeg(false);
            return;
        }

        x = (float) targetX;
        y = (float) targetY;
        lastLegDistance = (float) legLength;
        completedLegs++;
        if (--legsUntilHover == 0) {
            hovering = true;
            startPhase(2f + random.nextFloat());
            legsUntilHover = 2 + random.nextInt(3);
        } else {
            planLeg(false);
        }
    }

    private void updatePose(double elapsed) {
        double tilt = 0;
        if (turning) {
            double heading = startHeading + turnSign * TURN_RATE * elapsed;
            double sin = Math.sin(heading), cos = Math.cos(heading);
            x = (float) (startX + signedRadius * (sin - startSin));
            y = (float) (startY - signedRadius * (cos - startCos));
            headingRad = (float) wrap(heading);
            // At vertical, keep the facing from the side we approached.
            flip = Math.abs(cos) > 1e-6 ? cos < 0 : turnSign * sin < 0;
            tilt = turnTilt(heading);
        } else if (!hovering) {
            double traveled = speed * elapsed;
            x = (float) (arcEndX + directionX * traveled);
            y = (float) (arcEndY + directionY * traveled);
            tilt = straightTilt;
        }
        rotationRad = (float) approach(initialTilt, tilt, elapsed);
    }

    private double turnTilt(double heading) {
        // Near each axis the sine briefly outruns the sprite. Follow its tangent
        // from the rate limit until the sine catches up, even on a single long frame.
        double axis = Math.rint(heading / HALF_PI) * HALF_PI;
        double tangent = axis - turnSign * TILT_LIMIT_ANGLE;
        double target = tiltAt(heading);
        if (turnSign * (heading - tangent) <= 0) return target;
        if (turnSign * (tangent - startHeading) < 0) tangent = startHeading;
        return approach(tiltAt(tangent), target, Math.abs(heading - tangent) / TURN_RATE);
    }

    private static double approach(double from, double target, double seconds) {
        double limit = TILT_RATE * seconds;
        return MathUtils.clamp(target, from - limit, from + limit);
    }

    private static double tiltAt(double heading) {
        return MAX_TILT * Math.sin(2 * heading);
    }

    private void planLeg(boolean first) {
        startX = x;
        startY = y;
        startHeading = headingRad;
        startSin = Math.sin(startHeading);
        startCos = Math.cos(startHeading);
        speed = BASE_SPEED * (1 - SPEED_VARIATION + random.nextFloat() * 2 * SPEED_VARIATION);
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
        turning = turnDuration > 0;
        straightTilt = tiltAt((float) wrap(targetHeading));
        // Only the initial heading is assigned immediately. Every later one is reached along an arc.
        if (first) {
            headingRad = (float) wrap(targetHeading);
            flip = Math.cos(headingRad) < 0;
            rotationRad = (float) straightTilt;
        }
        startPhase(turning ? turnDuration : legLength / speed);
    }

    private boolean tryRoute(boolean first, double angle, double distance) {
        double heading = first ? angle : startHeading + angle;
        double radius = first || Math.abs(angle) < 1e-8 ? 0 : speed / (Math.signum(angle) * TURN_RATE);
        double vx = Math.cos(heading), vy = Math.sin(heading);
        double endX = startX + radius * (vy - startSin);
        double endY = startY - radius * (vx - startCos);
        double destinationX = endX + vx * distance, destinationY = endY + vy * distance;
        if (!navigationArea.contains(destinationX, destinationY)) return false;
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

    private static double wrap(double angle) {
        if (angle > Math.PI) angle -= TWO_PI;
        if (angle < -Math.PI) angle += TWO_PI;
        return angle;
    }
}
