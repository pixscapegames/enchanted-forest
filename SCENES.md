# How a visit works

Start in [EnchantedForestGame.render](core/src/main/java/games/pixscape/enchantedforest/EnchantedForestGame.java).
It clears the screen, checks focus and pause, and asks the director for one frame.
For gameplay, jump straight to [ForestScene.update](core/src/main/java/games/pixscape/enchantedforest/ForestScene.java).
For a door or a loading problem, open [SceneDirector](core/src/main/java/games/pixscape/enchantedforest/SceneDirector.java).

## Where to make a change

The classes below share the package `games.pixscape.enchantedforest`. Each platform launcher still starts the same application.

```text
core/src/main/java/games/pixscape/enchantedforest/
  EnchantedForestGame.java     LibGDX callbacks, engine ownership, project, reserves, error screen
  SceneDirector.java           One transition at a time, activation, suspension and shutdown
  GameScene.java               The callbacks a single visit may implement
  GameProgress.java            In-memory gold, diamonds and the one-time elf gift
  ForestScene.java             Murmures actors, touch binding and gameplay order
  ForestBounds.java            Ground geometry shared by the camera, enemies and creatures
  ForestCamera.java            Allowed camera centers and the existing mage correction
  ForestAnimations.java        Validation of the forest actors' animation clips
  MagePose.java                Mage transform, ground contact and layer
  GoldLootSystem.java          World-specific drawing registrations and layer placement
  GoldLootController.java      One pile, pickup and credit on arrival
core/src/test/java/games/pixscape/enchantedforest/
  SceneDirectorTest.java       Two destinations and deterministic load failures without GL
lwjgl3/src/test/java/games/pixscape/enchantedforest/
  SceneLifecycleSmokeTest.java Real World replacements, input, failure, retry and disposal
  AllocationReplay.java        Fixed-step input and frame measurements using ForestScene
```

## From a door to the next frame

1. A door calls `scenes.request(new Destination(...))` once on crossing. The director checks the exported name. The first accepted request wins and the current frame finishes.
2. On the next frame the director calls `exit()` while the old World is accessible. Detach input, cancel effects and return borrowed resources here. Pixscape owns World disposal.
3. The application installs a fresh camera and clears the previous visit's system hooks. `beforeLoad()` can configure the view and register fresh systems. Keep constructors free of World lookups. The particle and VFX reserves are shared engine settings.
4. Pixscape advances one loading step per frame. At READY, `enter(scenes)` resolves actors and attaches input. The visit receives the last valid size. Its first delta is zero.
5. The forest updates the mage, constrains the camera, updates elves, synchronizes mage effects, updates monsters, advances loot, refreshes the HUD and moves flying creatures. The camera can also correct the mage's position, so effect placement depends on this order.
6. The application calls `engine.update(seconds)` once for the World delta, actions and HUD, then `engine.render()` once for World processing and drawing. Artemis runs `GoldLootSystem` after VFX synchronization and before draw-list construction. Only the gameplay step credits arrivals.

Pause or focus loss clears gestures and suspends the mage. While suspended the scene can refresh placement and the HUD with zero elapsed time. Input resumes when both conditions clear.

A failed activation calls `exit()` even after a partial entry. A failed load leaves gameplay detached. Press **R** or tap to request a fresh forest visit. Closing the application disposes the engine and cancels an unfinished load.

## Add a destination

Suppose a project exports a scene named `Village`. The current demo exports only the forest. Put the following class in the same Java package and import `games.pixscape.runtime.engine.PixscapeEngine`.

```java
final class VillageScene implements GameScene {
    private final PixscapeEngine engine;
    private final GameProgress progress;
    private SceneDirector scenes;

    VillageScene(PixscapeEngine engine, GameProgress progress) {
        this.engine = engine;
        this.progress = progress;
    }

    @Override public String name() { return "Village"; }

    @Override public void enter(SceneDirector scenes) {
        this.scenes = scenes;
    }

    boolean onForestDoor() {
        return scenes.request(new ForestScene(engine, progress));
    }
}
```

In `ForestScene.enter`, save the supplied director in a field for the door handler. On crossing, call `scenes.request(new VillageScene(engine, progress))`. Wire the return door to `onForestDoor()`. The application loop and director stay unchanged. A destination that only displays a map can implement just `name()`.

Pass the same `GameProgress` on each trip. Store only values and stable keys there. Always resolve actors again in `enter`, even when a new World happens to reuse the same numeric IDs. Health and uncollected piles belong to the visit. The elf gift is marked when thrown. Leaving during collection preserves only the units already credited.

## Check the lifecycle

With a matching Pixscape Runtime on the classpath, run from the project root on Windows.

```powershell
.\gradlew.bat -x generateAssetList :core:test
.\gradlew.bat -x generateAssetList :lwjgl3:sceneLifecycleSmokeTest
```

The desktop test reuses Murmures for a second controller without adding a map. It deliberately throws a World configuration error to exercise recovery. Look for `SceneLifecycleSmokeTest passed` after the expected error.
