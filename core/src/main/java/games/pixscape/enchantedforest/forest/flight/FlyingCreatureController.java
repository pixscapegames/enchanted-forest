package games.pixscape.enchantedforest.forest.flight;

import games.pixscape.enchantedforest.forest.animation.AnimationSpeed;
import games.pixscape.enchantedforest.forest.animation.ForestAnimations;
import games.pixscape.enchantedforest.forest.terrain.ForestBounds;
import games.pixscape.runtime.api.AnimationDefinition;
import games.pixscape.runtime.api.AnimationFacade;
import games.pixscape.runtime.api.AuthoredGeometryFacade;
import games.pixscape.runtime.api.EntitiesAPI;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.api.SpriteFacade;
import games.pixscape.runtime.api.TransformFacade;
import games.pixscape.runtime.engine.PixscapeEngine;

import java.util.Random;

/** Binds one flight to a Pixscape entity for the current forest visit. */
public final class FlyingCreatureController {
    private static final String[] ENTITY_NAMES = {
        "flying_creature_1", "flying_creature_2", "flying_creature_3", "flying_creature_4"
    };

    private final TransformFacade transform;
    private final SpriteFacade sprite;
    final CreatureFlight flight;

    public static FlyingCreatureController[] createAll(PixscapeEngine engine, ForestBounds terrain, long seed) {
        EntitiesAPI entities = engine.api().entities();
        AnimationDefinition wings = ForestAnimations.require(engine, "flying_creature");
        FlyingCreatureController[] controllers = new FlyingCreatureController[ENTITY_NAMES.length];
        for (int i = 0; i < controllers.length; i++) {
            // Each creature draws from its own stream, independently of the other actors.
            controllers[i] = new FlyingCreatureController(entities, ENTITY_NAMES[i], wings, terrain, new Random(seed + i));
        }
        return controllers;
    }

    private FlyingCreatureController(EntitiesAPI entities, String name, AnimationDefinition wings,
                                     ForestBounds terrain, Random random) {
        EntityRef creature = entities.requireName(name);
        transform = creature.transform();
        sprite = creature.sprite();
        startWingAnimation(creature.animation(), wings, name);
        ForestBounds flightArea = terrain.insetCircle(spriteRadius(creature.geometry(), name));
        flight = new CreatureFlight(flightArea, transform.x(), transform.y(), random);
        applyPose();
    }

    public void update(float deltaSeconds) {
        flight.update(deltaSeconds * AnimationSpeed.flyingCreatures());
        applyPose();
    }

    private void applyPose() {
        if (transform.x() != flight.x || transform.y() != flight.y) transform.setPosition(flight.x, flight.y);
        if (transform.rotationRad() != flight.rotationRad) transform.setRotationRad(flight.rotationRad);
        sprite.setFlip(flight.flip, false);
    }

    private void startWingAnimation(AnimationFacade animation, AnimationDefinition wings, String name) {
        if (!sprite.exists() || !animation.exists()) {
            throw new IllegalStateException("Entity '" + name + "' must be an animated sprite");
        }
        // The wings keep beating during a hover, independently of the flight clock.
        animation.play(wings.assetId(), wings.currentClip()).setLoop(true)
            .setFps(wings.fps() * AnimationSpeed.flyingCreatures());
    }

    private float spriteRadius(AuthoredGeometryFacade geometry, String name) {
        float width = geometry.width(), height = geometry.height();
        if (!(width > 0 && height > 0)) {
            throw new IllegalStateException("Invalid creature dimensions: " + name);
        }

        // The farthest scaled corner bounds the sprite at every tilt, even with an off-center pivot.
        float dx = scaledExtent(width, transform.originX(), transform.scaleX());
        float dy = scaledExtent(height, transform.originY(), transform.scaleY());
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    private static float scaledExtent(float size, float origin, float scale) {
        return Math.max(Math.abs(origin), Math.abs(size - origin)) * Math.abs(scale);
    }
}
