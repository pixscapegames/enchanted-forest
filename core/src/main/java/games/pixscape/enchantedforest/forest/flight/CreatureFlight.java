package games.pixscape.enchantedforest.forest.flight;

import com.badlogic.gdx.math.MathUtils;
import games.pixscape.enchantedforest.forest.terrain.ForestBounds;

import java.util.Random;

/** Simulates one creature in pixels, seconds and radians. The controller reads the pose directly. */
final class CreatureFlight {
    enum Phase { TURN, STRAIGHT, HOVER }

    private static final int MIN_LEGS_BEFORE_HOVER = 2;
    private static final int MAX_LEGS_BEFORE_HOVER = 4;
    private static final float MIN_HOVER_SECONDS = 2f;
    private static final float MAX_HOVER_SECONDS = 3f;

    static final float MAX_TILT = (float) Math.toRadians(30);
    static final float TILT_RATE = (float) Math.toRadians(90);
    private static final double HALF_PI = Math.PI / 2;
    // At this distance from an axis, the slope of the target tilt reaches the rate limit.
    private static final double TILT_LIMIT_ANGLE = .5 * Math.acos(TILT_RATE / (2.0 * MAX_TILT * FlightPath.TURN_RATE));

    private final FlightPath path;
    private final Random random;
    private int legsUntilHover;
    private float initialTilt;
    private double straightTilt;

    float x, y, rotationRad, headingRad;
    boolean flip;
    Phase phase;
    double phaseDuration, phaseRemaining;
    int completedLegs;
    float lastLegDistance;

    CreatureFlight(ForestBounds area, float spawnX, float spawnY, Random random) {
        path = new FlightPath(area, random);
        this.random = random;
        legsUntilHover = randomLegCount();
        takeOff(spawnX, spawnY);
    }

    void update(float deltaSeconds) {
        double remaining = deltaSeconds;
        while (remaining > 0) {
            remaining = advancePhaseClock(remaining);
            updatePose(phaseDuration - phaseRemaining);
            if (phaseRemaining == 0) finishPhase();
        }
    }

    float speed() {
        return path.speed;
    }

    private void takeOff(float spawnX, float spawnY) {
        path.placeAt(spawnX, spawnY);
        alignWithTangent();
        flip = path.directionX < 0;
        rotationRad = (float) tiltAt(path.heading);
        path.planFirstLeg();
        startRoute();
    }

    private double advancePhaseClock(double availableSeconds) {
        double step = Math.min(availableSeconds, phaseRemaining);
        double remainder = availableSeconds - step;
        // A tiny tail can round away. Losing an entire phase would stall the loop.
        if (remainder == availableSeconds && step == phaseDuration) {
            throw new IllegalArgumentException("Flight delta too large to advance");
        }
        phaseRemaining -= step;
        return remainder;
    }

    private void finishPhase() {
        switch (phase) {
            case TURN:
                alignWithTangent();
                startStraightFlight();
                break;
            case STRAIGHT:
                finishLeg();
                break;
            case HOVER:
                planNextLeg();
                break;
        }
    }

    private void finishLeg() {
        lastLegDistance = (float) path.legLength;
        completedLegs++;
        legsUntilHover--;
        if (legsUntilHover == 0) startHover();
        else planNextLeg();
    }

    private void startHover() {
        float seconds = MIN_HOVER_SECONDS + random.nextFloat() * (MAX_HOVER_SECONDS - MIN_HOVER_SECONDS);
        startPhase(Phase.HOVER, seconds);
        legsUntilHover = randomLegCount();
    }

    private int randomLegCount() {
        return MIN_LEGS_BEFORE_HOVER + random.nextInt(MAX_LEGS_BEFORE_HOVER - MIN_LEGS_BEFORE_HOVER + 1);
    }

    private void planNextLeg() {
        path.planNextLeg();
        startRoute();
    }

    private void startRoute() {
        straightTilt = tiltAt(path.heading);
        double turnSeconds = path.turnDuration();
        if (turnSeconds > 0) startPhase(Phase.TURN, turnSeconds);
        else startStraightFlight();
    }

    private void startStraightFlight() {
        startPhase(Phase.STRAIGHT, path.legLength / path.speed);
    }

    private void startPhase(Phase next, double seconds) {
        phase = next;
        phaseDuration = phaseRemaining = seconds;
        initialTilt = rotationRad;
    }

    private void updatePose(double elapsedSeconds) {
        // Sample from the phase start so the pose does not depend on frame count.
        switch (phase) {
            case TURN:
                followTurn(elapsedSeconds);
                break;
            case STRAIGHT:
                followStraightLeg(elapsedSeconds);
                break;
            case HOVER:
                rotationRad = approachTilt(0, elapsedSeconds);
                break;
        }
    }

    private void followTurn(double elapsedSeconds) {
        double heading = path.startHeading + path.turnSign * FlightPath.TURN_RATE * elapsedSeconds;
        double sin = Math.sin(heading), cos = Math.cos(heading);
        x = (float) path.arcX(sin);
        y = (float) path.arcY(cos);
        headingRad = (float) FlightPath.wrap(heading);
        // At vertical, keep the facing from the side we approached.
        flip = Math.abs(cos) > 1e-6 ? cos < 0 : path.turnSign * sin < 0;
        rotationRad = approachTilt(turnTilt(heading), elapsedSeconds);
    }

    private void followStraightLeg(double elapsedSeconds) {
        double distance = path.speed * elapsedSeconds;
        x = (float) (path.tangentX + path.directionX * distance);
        y = (float) (path.tangentY + path.directionY * distance);
        rotationRad = approachTilt(straightTilt, elapsedSeconds);
    }

    private void alignWithTangent() {
        x = (float) path.tangentX;
        y = (float) path.tangentY;
        headingRad = (float) path.heading;
    }

    private double turnTilt(double heading) {
        // Near each axis the sine briefly outruns the sprite. Follow its tangent
        // from the rate limit until the sine catches up, even on a single long frame.
        double axis = Math.rint(heading / HALF_PI) * HALF_PI;
        double tangent = axis - path.turnSign * TILT_LIMIT_ANGLE;
        double target = tiltAt(heading);
        if (path.turnSign * (heading - tangent) <= 0) return target;
        if (path.turnSign * (tangent - path.startHeading) < 0) tangent = path.startHeading;
        return approach(tiltAt(tangent), target, Math.abs(heading - tangent) / FlightPath.TURN_RATE);
    }

    private float approachTilt(double target, double elapsedSeconds) {
        return (float) approach(initialTilt, target, elapsedSeconds);
    }

    private static double approach(double from, double target, double seconds) {
        double limit = TILT_RATE * seconds;
        return MathUtils.clamp(target, from - limit, from + limit);
    }

    private static double tiltAt(double heading) {
        return MAX_TILT * Math.sin(2 * heading);
    }
}
