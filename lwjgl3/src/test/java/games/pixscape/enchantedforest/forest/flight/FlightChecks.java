package games.pixscape.enchantedforest.forest.flight;

import games.pixscape.enchantedforest.forest.animation.AnimationSpeed;
import games.pixscape.enchantedforest.forest.terrain.ForestBounds;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.component.AABBComponent;
import games.pixscape.runtime.engine.PixscapeEngine;

import static games.pixscape.enchantedforest.forest.flight.CreatureFlight.Phase.HOVER;

/** Desktop checks use the private flight state alongside the rendered sprite. */
public final class FlightChecks {
    private int assertions;

    public static int simulate(PixscapeEngine engine, ForestBounds terrain) {
        FlightChecks checks = new FlightChecks();
        checks.checkFlyingCreature(engine, terrain);
        return checks.assertions;
    }

    private void check(boolean value, String message) {
        assertions++;
        if (!value) throw new AssertionError(message);
    }

    private void checkFlyingCreature(PixscapeEngine engine, ForestBounds background) {
        FlyingCreatureController[] flying = FlyingCreatureController.createAll(engine, background, 42);
        check(flying.length == 4, "four independent controllers created");
        EntityRef[] creatures = new EntityRef[4];
        AABBComponent[] boxes = new AABBComponent[4];
        float[] scales = new float[4], previousX = new float[4], previousY = new float[4], previousTime = new float[4];
        float[] previousHeading = new float[4], previousTilt = new float[4];
        boolean[] hovering = new boolean[4], sawLeft = new boolean[4], sawRight = new boolean[4], sawHover = new boolean[4];
        boolean independentPauses = false;
        for (int n = 0; n < 4; n++) {
            creatures[n] = engine.api().entities().requireName("flying_creature_" + (n + 1));
            boxes[n] = engine.api().ecs().mapper(AABBComponent.class).get(creatures[n].entityId());
            scales[n] = creatures[n].transform().scaleX();
        }
        for (int i = 0; i < 240; i++) {
            for (int n = 0; n < 4; n++) {
                hovering[n] = flying[n].flight.phase == HOVER && flying[n].flight.phaseRemaining > .25f;
                previousTime[n] = creatures[n].animation().stateTime();
                previousX[n] = creatures[n].transform().x();
                previousY[n] = creatures[n].transform().y();
                previousHeading[n] = flying[n].flight.headingRad;
                previousTilt[n] = creatures[n].transform().rotationRad();
                flying[n].update(.25f);
            }
            engine.update(.25f);
            engine.render();
            for (int n = 0; n < 4; n++) {
                EntityRef creature = creatures[n];
                AABBComponent box = boxes[n];
                check(creature.sprite().flipX() == flying[n].flight.flip, "creature sprite uses its own flight flip");
                check(Math.abs(creature.transform().rotationRad()) <= CreatureFlight.MAX_TILT, "creature tilt capped");
                double headingChange = flying[n].flight.headingRad - previousHeading[n];
                check(Math.abs(Math.atan2(Math.sin(headingChange), Math.cos(headingChange)))
                    <= FlightPath.TURN_RATE * .25f + .001f, "runtime heading turns gradually");
                check(Math.abs(creature.transform().rotationRad() - previousTilt[n])
                    <= CreatureFlight.TILT_RATE * .25f + .001f, "runtime sprite inclination turns gradually");
                check(creature.transform().scaleX() == scales[n], "each authored scale preserved");
                check(background.contains(box.minX, box.minY) && background.contains(box.maxX, box.maxY)
                    && background.contains(box.minX, box.maxY) && background.contains(box.maxX, box.minY),
                    "entire rotated creature stays inside background");
                check(creature.animation().isPlaying() && creature.animation().isLooping(), "wings keep looping");
                if (hovering[n]) {
                    check(creature.transform().x() == previousX[n] && creature.transform().y() == previousY[n],
                        "runtime hovering is stationary");
                    check(creature.animation().stateTime() > previousTime[n], "wing playback continues during hover");
                    sawHover[n] = true;
                }
                sawLeft[n] |= creature.sprite().flipX();
                sawRight[n] |= !creature.sprite().flipX();
                independentPauses |= (flying[n].flight.phase == HOVER) != (flying[0].flight.phase == HOVER);
                if (i == 0) {
                    for (int other = 0; other < n; other++) {
                        float dx = creature.transform().x() - previousX[n];
                        float dy = creature.transform().y() - previousY[n];
                        float otherDx = creatures[other].transform().x() - previousX[other];
                        float otherDy = creatures[other].transform().y() - previousY[other];
                        check(Math.abs(dx - otherDx) + Math.abs(dy - otherDy) > .01f,
                            "each pair starts with a different travel vector, not just a different position");
                    }
                }
            }
        }
        for (int n = 0; n < 4; n++) {
            check(sawLeft[n] && sawRight[n] && sawHover[n], "each creature flies both ways and hovers independently");
        }
        check(independentPauses, "hover timers are not synchronized");
    }


    public static void checkSpeed(PixscapeEngine engine, ForestBounds terrain) {
        FlyingCreatureController flying = FlyingCreatureController.createAll(engine, terrain, 42)[0];
        EntityRef flyer = engine.api().entities().requireName("flying_creature_1");
        near(flyer.animation().fps(), engine.api().animations().definition("flying_creature").fps()
            * AnimationSpeed.flyingCreatures(), "wing fps");
        float x = flying.flight.x;
        float y = flying.flight.y;
        flying.update(.1f / AnimationSpeed.flyingCreatures());
        near((float) Math.hypot(flying.flight.x - x, flying.flight.y - y), .1f * flying.flight.speed(), "flight speed");
    }

    private static void near(float actual, float expected, String message) {
        if (!(Math.abs(actual - expected) < .001f))
            throw new AssertionError(message + ": expected " + expected + ", got " + actual);
    }
}
