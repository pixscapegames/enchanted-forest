package games.pixscape.enchantedforest.scene;

/** A single visit. A new World needs new actor references, even on a return trip. */
public interface GameScene {
    String name();

    /** Configure the next load without acquiring actors or input. */
    default void beforeLoad() {}

    /** The World is READY. Keep the director only if this visit has exits. */
    default void enter(SceneDirector scenes) {}

    default void resize(int width, int height) {}

    /** Placement and HUD refresh still run with a zero delta. */
    default void update(float seconds, boolean inputEnabled) {}

    default void suspend() {}

    /** Release the visit's resources, even if enter only completed in part. */
    default void exit() {}
}
