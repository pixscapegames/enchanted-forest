package games.pixscape.enchantedforest.forest.animation;

import games.pixscape.runtime.api.AnimationDefinition;
import games.pixscape.runtime.engine.PixscapeEngine;

/** Shared validation for the clips used by the forest actors. */
public final class ForestAnimations {
    private ForestAnimations() {}

    public static AnimationDefinition require(PixscapeEngine engine, String asset) {
        AnimationDefinition def;
        try {
            def = engine.api().animations().definition(asset);
        } catch (IllegalArgumentException missing) {
            throw new IllegalStateException("Missing animation: " + asset, missing);
        }
        if (!(def.fps() > 0) || def.defaultClipInfo() == null) {
            throw new IllegalStateException("Invalid animation clip: " + asset + "/" + def.currentClip());
        }
        return def;
    }
}
