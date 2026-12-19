package games.pixscape.enchantedforest;

import games.pixscape.runtime.api.AnimationFacade;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.engine.PixscapeEngine;
import java.util.Random;

/** The two dances share their opening pose. Switch only after a complete cycle. */
final class ElfDance {
    private final AnimationFacade animation;
    private final Random random;
    private final float fps;
    private boolean jig, repeated;

    static EntityRef duo(PixscapeEngine engine) {
        // Earlier Murmures exports named the same pair after their first dance.
        int id = engine.firstEntityByName("elfes");
        return id >= 0 ? engine.api().entities().requireEntityId(id)
            : engine.api().entities().requireName("duo_balancier");
    }

    ElfDance(AnimationFacade animation, Random random) {
        this.animation = animation;
        this.random = random;
        fps = animation.fps(); // Selecting an asset restores its own FPS instead of the scene tempo.
        jig = random.nextBoolean();
        playDance();
    }

    void update(float delta) {
        if (delta <= 0 || !animation.isFinished()) return;
        if (!repeated && random.nextInt(4) == 0) {
            repeated = true;
            animation.restart();
        } else {
            repeated = false;
            jig = !jig;
            playDance();
        }
    }

    private void playDance() {
        animation.play(jig ? "duo_gigue" : "duo_balancier", null).setFps(fps).setLoop(false);
    }
}
