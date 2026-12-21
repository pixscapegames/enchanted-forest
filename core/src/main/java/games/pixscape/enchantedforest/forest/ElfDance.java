package games.pixscape.enchantedforest.forest;

import games.pixscape.runtime.api.AnimationFacade;

import java.util.Random;

/** The two dances share their opening pose. Switch only after a complete cycle. */
final class ElfDance {
    private final AnimationFacade animation;
    private final Random random;
    private final float fps;
    private boolean jig, repeated;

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
