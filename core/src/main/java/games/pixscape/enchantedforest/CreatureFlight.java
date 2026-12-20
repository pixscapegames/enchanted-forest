package games.pixscape.enchantedforest;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;

import java.util.Random;

/**
 * Fly along a circle, leave on a tangent, then carry the circle along that line.
 * The allowed region for its center is convex, so checking the destination
 * protects the whole segment and leaves a safe turn available at the other end.
 */
final class CreatureFlight {
    static final float MAX_LEG_DISTANCE = 700f;
    static final float BASE_SPEED = 160f;
    static final float SPEED_VARIATION = .12f;
    static final float MAX_TILT = (float) Math.toRadians(30);
    static final float TURN_RATE = (float) Math.toRadians(90);
    static final float TILT_RATE = (float) Math.toRadians(90);
    private static final float MAX_RADIUS = BASE_SPEED * (1 + SPEED_VARIATION) / TURN_RATE;
    private static final double TWO_PI = Math.PI * 2;
    private static final double HALF_PI = Math.PI / 2;
    // At this angle from an axis, |d(MAX_TILT * sin(2 * heading))/dt| reaches TILT_RATE.
    private static final double TILT_LIMIT_ANGLE = .5 * Math.acos(TILT_RATE / (2.0 * MAX_TILT * TURN_RATE));

    private final ForestBounds turnCenters;
    private final Vector2 travel = new Vector2();
    private final Random random;
    private double centerX, centerY, arcEndX, arcEndY;
    private double startHeading, targetHeading, signedRadius, turnSign;
    private double straightTilt;
    private double directionX, directionY, legLength;
    private float initialTilt;
    private int legsUntilHover;
    float x, y, speed, rotationRad, headingRad;
    boolean flip, hovering, turning;
    double phaseDuration, phaseRemaining;
    float lastLegDistance;
    int completedLegs;

    CreatureFlight(ForestBounds area, float x, float y, Random random) {
        // The controller already accounts for the rotated sprite. Reserve one full
        // turn here so every point on the arc is safe, regardless of its sweep.
        turnCenters = area.insetCircle(MAX_RADIUS);
        this.random = random;
        legsUntilHover = 2 + random.nextInt(3);
        takeOff(x, y);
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
            headingRad = (float) targetHeading;
            startPhase(legLength / speed);
            return;
        }
        if (hovering) {
            hovering = false;
            planNextLeg();
            return;
        }

        // Transport the circle along the tangent. Its new center is safe even
        // when there is no space to change the turn direction or radius.
        centerX += directionX * legLength;
        centerY += directionY * legLength;
        lastLegDistance = (float) legLength;
        completedLegs++;
        if (--legsUntilHover == 0) {
            hovering = true;
            startPhase(2f + random.nextFloat());
            legsUntilHover = 2 + random.nextInt(3);
        } else {
            planNextLeg();
        }
    }

    private void updatePose(double elapsed) {
        double tilt = 0;
        if (turning) {
            double heading = startHeading + turnSign * TURN_RATE * elapsed;
            double sin = Math.sin(heading), cos = Math.cos(heading);
            x = (float) (centerX + signedRadius * sin);
            y = (float) (centerY - signedRadius * cos);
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

    private void takeOff(float spawnX, float spawnY) {
        speed = randomSpeed();
        targetHeading = randomAngle();
        signedRadius = Math.copySign(speed / (double) TURN_RATE, targetHeading);
        double sin = Math.sin(targetHeading), cos = Math.cos(targetHeading);
        centerX = spawnX - signedRadius * sin;
        centerY = spawnY + signedRadius * cos;
        if (!turnCenters.contains(centerX, centerY)) {
            turnCenters.clamp((float) centerX, (float) centerY, travel);
            centerX = travel.x;
            centerY = travel.y;
        }
        x = (float) (centerX + signedRadius * sin);
        y = (float) (centerY - signedRadius * cos);
        headingRad = (float) targetHeading;
        flip = cos < 0;
        rotationRad = (float) tiltAt(targetHeading);
        startRoute(0);
    }

    private void planNextLeg() {
        float nextSpeed = randomSpeed();
        double angle = randomAngle();
        chooseTurnCircle(nextSpeed, angle);
        startRoute(Math.abs(angle));
    }

    private void chooseTurnCircle(float nextSpeed, double angle) {
        // Both circles touch the same tangent. Their centers differ by the
        // change in signed radius along the normal (-directionY, directionX).
        double radius = Math.copySign(nextSpeed / (double) TURN_RATE, angle);
        double shift = radius - signedRadius;
        double cx = centerX - shift * directionY;
        double cy = centerY + shift * directionX;
        if (!turnCenters.contains(cx, cy)) return; // Keep the transported circle and speed.
        centerX = cx;
        centerY = cy;
        signedRadius = radius;
        speed = nextSpeed;
    }

    private void startRoute(double turnAngle) {
        startHeading = targetHeading;
        turnSign = Math.signum(signedRadius);
        chooseStraightLeg(startHeading + turnSign * turnAngle);

        double sweep = wrap(targetHeading - startHeading);
        // A redirected leg may require passing the long way around the safe circle.
        if (sweep * turnSign < 0) sweep += turnSign * TWO_PI;
        turning = sweep != 0;
        startPhase(turning ? Math.abs(sweep) / TURN_RATE : legLength / speed);
    }

    private void chooseStraightLeg(double heading) {
        // Uniform area sampling favors longer flights without imposing a minimum.
        double distance = MAX_LEG_DISTANCE * Math.sqrt(1 - random.nextFloat());
        directionX = Math.cos(heading);
        directionY = Math.sin(heading);
        double dx = directionX * distance, dy = directionY * distance;
        if (!turnCenters.contains(centerX + dx, centerY + dy)) {
            turnCenters.fitDisplacement(centerX, centerY, dx, dy, MAX_LEG_DISTANCE, travel);
            dx = travel.x;
            dy = travel.y;
            distance = Math.sqrt(dx * dx + dy * dy);
            directionX = dx / distance;
            directionY = dy / distance;
            heading = Math.atan2(dy, dx);
        }
        targetHeading = wrap(heading);
        straightTilt = tiltAt(targetHeading);
        legLength = Math.min(distance, MAX_LEG_DISTANCE);
        // The straight segment is tangent to the circle at the end of the turn.
        arcEndX = centerX + signedRadius * directionY;
        arcEndY = centerY - signedRadius * directionX;
    }

    private float randomSpeed() {
        return BASE_SPEED * (1 - SPEED_VARIATION + random.nextFloat() * 2 * SPEED_VARIATION);
    }

    private double randomAngle() {
        return random.nextDouble() * TWO_PI - Math.PI;
    }

    private static double wrap(double angle) {
        if (angle > Math.PI) angle -= TWO_PI;
        if (angle < -Math.PI) angle += TWO_PI;
        return angle;
    }
}
