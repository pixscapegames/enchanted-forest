# Follow a frame

Start with [EnchantedForestGame.render](core/src/main/java/games/pixscape/enchantedforest/EnchantedForestGame.java). All launchers use this entry point, including [TeaVM](teavm/src/main/java/games/pixscape/enchantedforest/teavm/TeaVMLauncher.java) for JavaScript and WasmGC. The [combined Web build](README.md#teavm-on-webgl2) selects a backend before the game starts. Scene lighting and lifecycle stay under game control.

1. The application clears the screen and combines pause and focus into one input flag. [SceneDirector.frame](core/src/main/java/games/pixscape/enchantedforest/scene/SceneDirector.java) advances a pending load or updates the active visit.
2. [ForestScene.update](core/src/main/java/games/pixscape/enchantedforest/forest/ForestScene.java) reads input, advances the mage, follows with the camera, checks the elves, synchronizes mage effects and updates the monsters. The camera stops at the terrain edge while the mage can keep walking.
3. Both loot sources have now run. The scene advances pickups and flights, refreshes the HUD and moves the flying creatures. Only individual HUD arrivals credit the shared balance.
4. `EnchantedForestGame.present` calls `engine.update` and `engine.render` once. Artemis calls `LootSystem.processSystem` after VFX synchronization and before draw-list construction to position particles in their layers.

## Where to make a change

Under `core/src/main/java/games/pixscape/enchantedforest` the entry point owns the engine, reserves and load errors. Each package below has a narrower lifetime or role.

```text
scene/              GameScene, SceneDirector and GameProgress across visits
forest/             ForestScene and the oak encounter (ElfAppearanceController, ElfDance)
  mage/             MageInput, MageController, locomotion, actions, animations and effects
  monsters/         MonsterGroup for slots and arbitration, MonsterController for contacts,
                    MonsterBrain for movement and state, PreparedMonster for shared clips
  flight/           FlyingCreatureController, CreatureFlight and FlightPath
  loot/             LootSystem for deposits and pickups, LootController for one pile,
                    LootKind for the effect and counter IDs
  terrain/          ForestBounds and swept ground contact
  animation/        AnimationSpeed and ForestAnimations for shared rates and clip checks
  view/             GameHud
```

The forest sets up `engine.api().camera().follow(mage.transform())` once per visit. `MagePose` supplies the current visual origin before the hierarchy publishes. `camera.sync()` frames it before the elves and combat read the view. The Runtime applies the full terrain bounds and the forest chooses the zoom on resize.

A monster resolves its jets, staff and rotation contacts before proposing a strike. The group applies at most one hit after all actors have had the same opportunity. The closest feet win, then the original slot. The oak uses a single circle scaled to the shorter visible side. Throwing the gift marks it as given. Leaving during collection preserves only the units already credited.

## Add a destination

Suppose a project exports a second scene named `Village`. The current demo exports only `Murmures`. Implement [GameScene](core/src/main/java/games/pixscape/enchantedforest/scene/GameScene.java) in a new source file. This minimal visit displays the exported map and accepts a fresh destination for its return door.

```java
package games.pixscape.enchantedforest.village;

import games.pixscape.enchantedforest.scene.GameScene;
import games.pixscape.enchantedforest.scene.SceneDirector;

public final class VillageScene implements GameScene {
    private final GameScene returnVisit;
    private SceneDirector scenes;

    public VillageScene(GameScene returnVisit) {
        this.returnVisit = returnVisit;
    }

    @Override public String name() { return "Village"; }

    @Override public void enter(SceneDirector scenes) {
        this.scenes = scenes;
    }

    public boolean onReturnDoor() {
        return scenes.request(returnVisit);
    }
}
```

In `ForestScene`, import `games.pixscape.enchantedforest.village.VillageScene`. Store the director passed to `enter` in a field named `scenes`. On crossing the door, call `scenes.request(new VillageScene(new ForestScene(engine, progress)))`. Wire the village exit to `onReturnDoor()`. The new forest shares the playthrough's progress and acquires its own actors at READY. Pass the same progress into the village too if it needs the counters.

- Keep constructors free of World lookups. The first accepted request wins. The current frame finishes, then `exit` detaches input and releases effects before World replacement.
- Use `beforeLoad` to configure the camera and register systems. Loading advances one step per frame. Resolve entities in `enter`, even when numeric IDs repeat. The latest valid resize and a zero-delta frame follow activation.
- Pause or focus loss suspends input. Placement and HUD updates can still run with zero elapsed time. Make `exit` safe after partial entry. A failed load can be retried with **R** or a tap.

## Check the lifecycle

With a matching Runtime on the classpath, run from the project root on Windows.

```powershell
.\gradlew.bat -x generateAssetList :core:test
.\gradlew.bat -x generateAssetList :lwjgl3:sceneLifecycleSmokeTest
```

[SceneDirectorTest](core/src/test/java/games/pixscape/enchantedforest/scene/SceneDirectorTest.java) exercises two destinations without GL. [SceneLifecycleSmokeTest](lwjgl3/src/test/java/games/pixscape/enchantedforest/SceneLifecycleSmokeTest.java) reuses the forest export for real World replacements, partial collection and interrupted loads. Its intentional configuration failure should be followed by `SceneLifecycleSmokeTest passed`.
