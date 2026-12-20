package games.pixscape.enchantedforest;

import games.pixscape.runtime.api.AnimationDefinition;
import games.pixscape.runtime.api.AuthoredGeometryFacade;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.api.SpriteFacade;
import games.pixscape.runtime.api.TransformFacade;
import games.pixscape.runtime.engine.PixscapeEngine;
import java.util.Random;

/** One independent flight controller per named creature, sharing only the animation asset. */
final class FlyingCreatureController {
    private static final String[] ENTITY_NAMES = {
        "flying_creature_1", "flying_creature_2", "flying_creature_3", "flying_creature_4"
    };
    private final TransformFacade transform;
    private final SpriteFacade sprite;
    final CreatureFlight flight;

    static FlyingCreatureController[] createAll(PixscapeEngine engine, ForestBounds background) {
        return createAll(engine, background, new Random().nextLong());
    }

    static FlyingCreatureController[] createAll(PixscapeEngine engine, ForestBounds background, long seed) {
        FlyingCreatureController[] controllers = new FlyingCreatureController[ENTITY_NAMES.length];
        for (int i = 0; i < controllers.length; i++) {
            // Separate, distinct seeds even when all controllers are created in the same millisecond.
            controllers[i] = new FlyingCreatureController(engine, background, ENTITY_NAMES[i], new Random(seed + i));
        }
        return controllers;
    }

    private FlyingCreatureController(PixscapeEngine engine, ForestBounds background, String entityName, Random random) {
        EntityRef creature = engine.api().entities().requireName(entityName);
        transform = creature.transform();
        sprite = creature.sprite();
        if (!sprite.exists() || !creature.animation().exists()) {
            throw new IllegalStateException("Entity '" + entityName + "' must be an animated sprite");
        }
        AnimationDefinition animation = EnchantedForestGame.requireAnimation(engine, "flying_creature");
        creature.animation().play(animation.assetId(), animation.currentClip()).setLoop(true)
            .setFps(animation.fps() * AnimationSpeed.FLYING_CREATURES);

        AuthoredGeometryFacade size = creature.geometry();
        if (!(size.width() > 0 && size.height() > 0))
            throw new IllegalStateException("Invalid creature dimensions: " + entityName);
        float extentX = Math.max(Math.abs(transform.originX()), Math.abs(size.width() - transform.originX()))
            * Math.abs(transform.scaleX());
        float extentY = Math.max(Math.abs(transform.originY()), Math.abs(size.height() - transform.originY()))
            * Math.abs(transform.scaleY());
        // A circumscribed radius keeps the entire animated quad inside at every tilt.
        float margin = (float) Math.sqrt(extentX * extentX + extentY * extentY);
        ForestBounds flightArea = background.inset(margin, margin);
        flight = new CreatureFlight(flightArea, transform.x(), transform.y(), random);
        applyPose();
    }

    void update(float delta) {
        flight.update(delta * AnimationSpeed.FLYING_CREATURES);
        applyPose();
    }

    private void applyPose() {
        if (transform.x() != flight.x || transform.y() != flight.y) transform.setPosition(flight.x, flight.y);
        if (transform.rotationRad() != flight.rotationRad) transform.setRotationRad(flight.rotationRad);
        sprite.setFlip(flight.flip, false);
        // Wing animation keeps playing during stationary flight; never restart it per frame.
    }
}
