package games.pixscape.enchantedforest.forest.flight;

import com.badlogic.gdx.math.Vector2;
import games.pixscape.enchantedforest.forest.terrain.ForestBounds;

import java.util.Random;

/**
 * One reusable turn and its straight exit. The whole circle fits inside the
 * terrain. Its center moves along the tangent inside a convex region, so a
 * safe turn is still available at the far end of every leg.
 */
final class FlightPath {
    static final float MAX_LEG_DISTANCE = 700f;
    static final float BASE_SPEED = 160f;
    static final float SPEED_VARIATION = .12f;
    static final float TURN_RATE = (float) Math.toRadians(90);
    private static final float MAX_RADIUS = BASE_SPEED * (1 + SPEED_VARIATION) / TURN_RATE;
    private static final double TWO_PI = Math.PI * 2;

    private final ForestBounds turnCenters;
    private final Random random;
    private final Vector2 travel = new Vector2();
    private double centerX, centerY, signedRadius;

    float speed;
    double startHeading, turnSign;
    double tangentX, tangentY, heading;
    double directionX, directionY, legLength;

    FlightPath(ForestBounds area, Random random) {
        this.random = random;
        turnCenters = area.insetCircle(MAX_RADIUS);
    }

    void placeAt(float spawnX, float spawnY) {
        speed = randomSpeed();
        setHeading(randomAngle());
        signedRadius = radiusFor(speed, heading);
        turnSign = Math.signum(signedRadius);
        centerX = spawnX - signedRadius * directionY;
        centerY = spawnY + signedRadius * directionX;
        if (!turnCenters.contains(centerX, centerY)) {
            turnCenters.clamp((float) centerX, (float) centerY, travel);
            centerX = travel.x;
            centerY = travel.y;
        }
        locateTangent();
    }

    void planFirstLeg() {
        // Take off along the spawn heading unless the terrain redirects us.
        startHeading = heading;
        planStraightLeg();
    }

    void planNextLeg() {
        moveCircleToDestination();
        float nextSpeed = randomSpeed();
        double turnAngle = randomAngle();
        chooseTurnCircle(nextSpeed, turnAngle);
        startHeading = heading;
        setHeading(startHeading + turnSign * Math.abs(turnAngle));
        planStraightLeg();
    }

    double turnDuration() {
        double sweep = wrap(heading - startHeading);
        // A redirected exit may require the long way around the safe circle.
        if (sweep * turnSign < 0) sweep += turnSign * TWO_PI;
        return Math.abs(sweep) / TURN_RATE;
    }

    double arcX(double sinHeading) {
        return centerX + signedRadius * sinHeading;
    }

    double arcY(double cosHeading) {
        return centerY - signedRadius * cosHeading;
    }

    private void moveCircleToDestination() {
        centerX += directionX * legLength;
        centerY += directionY * legLength;
    }

    private void chooseTurnCircle(float nextSpeed, double angle) {
        // Both circles touch the same tangent. Their centers differ by the
        // change in signed radius along the normal (-directionY, directionX).
        double radius = radiusFor(nextSpeed, angle);
        double shift = radius - signedRadius;
        double cx = centerX - shift * directionY;
        double cy = centerY + shift * directionX;
        if (!turnCenters.contains(cx, cy)) return; // Keep the transported circle and speed.
        centerX = cx;
        centerY = cy;
        signedRadius = radius;
        turnSign = Math.signum(radius);
        speed = nextSpeed;
    }

    private void setHeading(double radians) {
        // Evaluate the original angle before wrapping to preserve the exact direction.
        directionX = Math.cos(radians);
        directionY = Math.sin(radians);
        heading = wrap(radians);
    }

    private void planStraightLeg() {
        // Uniform area sampling favors longer flights without imposing a minimum.
        legLength = MAX_LEG_DISTANCE * Math.sqrt(1 - random.nextFloat());
        double dx = directionX * legLength, dy = directionY * legLength;
        if (!turnCenters.contains(centerX + dx, centerY + dy)) redirect(dx, dy);
        locateTangent();
    }

    private void redirect(double requestedX, double requestedY) {
        turnCenters.fitDisplacement(centerX, centerY, requestedX, requestedY, MAX_LEG_DISTANCE, travel);
        double dx = travel.x, dy = travel.y;
        double distance = Math.sqrt(dx * dx + dy * dy);
        directionX = dx / distance;
        directionY = dy / distance;
        heading = Math.atan2(dy, dx);
        legLength = Math.min(distance, MAX_LEG_DISTANCE);
    }

    private void locateTangent() {
        tangentX = arcX(directionY);
        tangentY = arcY(directionX);
    }

    private static double radiusFor(float speed, double angle) {
        return Math.copySign(speed / (double) TURN_RATE, angle);
    }

    private float randomSpeed() {
        return BASE_SPEED * (1 - SPEED_VARIATION + random.nextFloat() * 2 * SPEED_VARIATION);
    }

    private double randomAngle() {
        return random.nextDouble() * TWO_PI - Math.PI;
    }

    static double wrap(double radians) {
        if (radians > Math.PI) radians -= TWO_PI;
        if (radians < -Math.PI) radians += TWO_PI;
        return radians;
    }
}
