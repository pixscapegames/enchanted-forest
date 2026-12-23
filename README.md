# Enchanted Forest

Play a mage in the forest of Murmures. Cast lightning, hunt spiders and find the dancing elves.
Walk over a pile of gold and watch the 20 coins fly up to the HUD. Each one scores a point as it lands.

![Enchanted Forest](enchanted-forest.png)

This playable example uses [Pixscape Runtime](https://github.com/pixscapegames/pixscape-runtime)
and libGDX. The same Java game runs on Desktop, Android and the web with TeaVM.

[Run on Desktop](#run-on-desktop) · [Edit the scene](#edit-the-scene-in-pixscape-studio) · [Try three examples](#try-three-desktop-examples) · [Explore the code](#explore-the-code) · [Build for the web](#teavm-on-webgl2)

## Run on Desktop

Use **JDK 21** and a graphics driver with OpenGL 3.2 support. Gradle downloads
Pixscape Runtime 0.5.0 from Maven Central. The exported scene is included, so
you can run the game without installing Pixscape Studio.

On Windows, choose a checkout path with ASCII characters only. The Android
plugin checks the path even when you run the Desktop game.

Run the command for your platform from the game root.

**Windows**

```powershell
.\gradlew.bat :lwjgl3:run
```

**Linux or macOS**

If the wrapper isn't executable, run `chmod +x gradlew` once.

```sh
./gradlew :lwjgl3:run
```

Use the **arrow keys** to move and **Space** to cast lightning.

## Edit the scene in Pixscape Studio

On Windows, Studio 0.5.0 can drop accented characters from folder names
when you confirm the project settings. Use an ASCII path for the checkout.

1. Open [studio/enchanted-forest.json](studio/enchanted-forest.json) in
   [Pixscape Studio Free 0.5.0](https://github.com/pixscapegames/pixscape-studio-free/releases/tag/v0.5.0).
2. **Before saving or previewing**, open **File → Project settings…**.
   Under **Export Directory**, browse to the `assets` folder at the root of
   your local Enchanted Forest checkout and click **OK**. Studio resolves
   the initial value `assets` from its working directory, which may be
   outside your checkout.
3. Save **Murmures** to regenerate [assets/pixscape-project/](assets/pixscape-project/).
   You can now use Desktop or HTML Preview.

Repeat the export directory setup if you move the checkout. Studio can write
local paths back into the project files. Review those changes before committing.

## Try three Desktop examples

There are three small interactive demos in [lwjgl3/src/test](lwjgl3/src/test/java/games/pixscape/enchantedforest/forest/).
Each has a `main` method. Run one command at a time from the game root.

| Demo | Run on Windows | What to try |
| --- | --- | --- |
| [CameraTour](lwjgl3/src/test/java/games/pixscape/enchantedforest/forest/CameraTour.java) | `.\gradlew.bat :lwjgl3:cameraTour` | Press **Space** to replay the pan and zoom, **S** to shake the camera and **Esc** to resume tracking the mage. |
| [ActionExamples](lwjgl3/src/test/java/games/pixscape/enchantedforest/forest/ActionExamples.java) | `.\gradlew.bat :lwjgl3:actionExamples` | Move the pointer to guide the lights, click to fire and press **Space** to pause. Watch the butterfly turn along its Bézier curve. |
| [ParticleTour](lwjgl3/src/test/java/games/pixscape/enchantedforest/forest/ParticleTour.java) | `.\gradlew.bat :lwjgl3:particleTour` | Click to launch a shot. Steer with the pointer and hold **Space** to change the size, speed and color of the curved trail. |

Try changing `speed(300)` in `ActionExamples` and run it again. The butterfly follows
the same curve, with its heading taken from the path.

```java
actions.start(butterfly, actions.followPath(path).speed(300).faceDirection().forever());
```

If you prefer the IDE, run the example on the **lwjgl3 test classpath** with
`assets/` as the working directory. On macOS, add `-XstartOnFirstThread`.

## Explore the code

The game loads [the exported scene](assets/pixscape-project/), then Java connects
the authored objects to gameplay. To change the scene, follow the
[Studio setup steps](#edit-the-scene-in-pixscape-studio).

Start in [ForestScene.java](core/src/main/java/games/pixscape/enchantedforest/forest/ForestScene.java).
Look at `populate` to see how the camera follows the mage and how a disappearing enemy drops gold.

```java
camera = engine.api().camera().follow(mage.transform())
    .bounds(terrain.minX(), terrain.minY(), terrain.maxX(), terrain.maxY());
```

```java
monsters.onDisappearance(loot::dropGold);
```

Then follow `update`. The monster group delivers disappearances before the pickup check,
so the mage can cross a new pile in the same step. The [scene guide](SCENES.md)
walks through a frame, HUD binding, return visits and adding a second destination.

| Try a change | Start here |
| --- | --- |
| Change the pace of the mage, enemies or wing beats | [AnimationSpeed](core/src/main/java/games/pixscape/enchantedforest/forest/animation/AnimationSpeed.java) |
| Play an animation on an entity placed in Studio | [FlyingCreatureController](core/src/main/java/games/pixscape/enchantedforest/forest/flight/FlyingCreatureController.java) |
| Find placed enemies before spawning the group | [MonsterController.removePreviews](core/src/main/java/games/pixscape/enchantedforest/forest/monsters/MonsterController.java) |
| Add another reaction to a disappearance | [MonsterGroup](core/src/main/java/games/pixscape/enchantedforest/forest/monsters/MonsterGroup.java) |
| Follow coins from the world into the HUD | [LootSystem](core/src/main/java/games/pixscape/enchantedforest/forest/loot/LootSystem.java) |

After `READY`, this query returns one root per spider in the current scene.

```java
var spiders = engine.api().gameObjects().findRoots("spider");
```

The result is a snapshot. Enchanted Forest removes the preview actors **before**
spawning enemies because they share the same source asset. A later query would find
the live enemies too. Keep this lookup out of the frame loop.

## Keyboard controls

| Key | Action |
| --- | --- |
| Arrow keys | Move the mage |
| B | Strike nearby enemies with the staff once per press, facing left or right |
| Space | Cast lightning |
| Enter | Spin for up to 5 seconds while moving with the arrow keys |
| I | Cast an incantation that immobilizes enemies for 5 seconds |

## Android touch controls

| Gesture | Action |
| --- | --- |
| Swipe and hold | Move in one of eight directions. Steer around the starting point and lift your finger to stop. |
| Tap | Cast lightning in the direction the mage is facing horizontally. |
| Double tap near the same spot | Cast an incantation that immobilizes enemies for 5 seconds. |

A single tap waits 250 ms for a possible second tap. A double tap casts only the incantation.

## Animation and movement speed

Edit [AnimationSpeed.java](core/src/main/java/games/pixscape/enchantedforest/forest/animation/AnimationSpeed.java) and rebuild.
Set `MAGE = scaled(1f)` for the authored speed or `MONSTERS = scaled(0.5f)` for half the authored enemy speed.
`FLYING_CREATURES` controls flight and wing beats. `GLOBAL` multiplies all three settings.

Each positive multiplier scales movement and clip playback together, including turns, attacks and hit reactions.
Spawn intervals, projectile flight and the five-second rotation and incantation durations stay in real game time.

## TeaVM on WebGL2

Build the combined site from the game root with JDK 21. The project uses
gdx-teavm 1.7.1, TeaVM 0.17.1, LibGDX 1.14.2 and Artemis-ODB 2.3.0.

```powershell
.\gradlew.bat --no-parallel --max-workers=1 :teavm:webDist
python -m http.server 8080 --bind 127.0.0.1 --directory teavm/build/dist/web
```

Open http://127.0.0.1:8080/ or deploy the **contents** of
`teavm/build/dist/web/` together under a directory URL such as `/demo/`.
Keep the trailing slash, case, relative paths and shared asset tree. Serve
`.wasm` as `application/wasm`. Avoid file URLs and HTML rewrites for missing
files. The site requires WebGL2 and the auxiliary gdx-teavm runtime.

The [launcher](teavm/src/main/web/launch.js) checks WasmGC support before
requesting `app.wasm`. Without it, the site loads `app.js`. A failed
WasmGC module load before entry logs one warning and tries JS once.
Once the game starts, content and shader failures remain visible. For
diagnostics use `?backend=wasm` or `?backend=js` to disable fallback.
The backend leaves the scene lighting settings unchanged. Murmures uses
multipass lighting by default. Prefer WasmGC for Desktop replay fidelity.
JavaScript rounding and event timing can change the outcome of combat.

<details>
<summary>Single-backend builds, deployment and Runtime updates</summary>

For a single backend, the standalone outputs and servers remain available.

```powershell
.\gradlew.bat :teavm:gdx_teavm_web_js_build :teavm:gdx_teavm_web_wasm_build
```

Run one server at a time. Leave the command running while playing, then
press Ctrl+C to stop it.

```powershell
.\gradlew.bat :teavm:gdx_teavm_web_js_run
.\gradlew.bat :teavm:gdx_teavm_web_wasm_run
```

| Target | Local server | Distribute the contents of |
| --- | --- | --- |
| JavaScript | http://localhost:8081/ | `teavm/build/dist/js/webapp/` |
| WasmGC | http://localhost:8082/ | `teavm/build/dist/wasm/webapp/` |

Use HTTP with the `application/wasm` MIME type for Wasm files. Both builds
require WebGL2. The Wasm build also requires WasmGC. The build stages the game
assets and Runtime shaders without modifying the export. On Windows the
two generators run inside Gradle to avoid CreateProcess error 206.

The Web module applies [the Runtime convention](gradle/pixscape-teavm.gradle)
once. When updating the Runtime, copy `gradle/pixscape-teavm.gradle` from
the matching Web JAR into the same path here. `discoverArtemis` inspects
the compiled core and dependencies. See `teavm/build/discovery/reasons.tsv`
for the resulting grants. The Web JAR supplies the standard scene, prefab,
tileset and HUD rules. No game service or prefab list is required. Declare
custom JSON types reached only through strings or erased types with
`pixscapeJsonModels` in `gradle.properties`. Use comma-separated JVM binary
names, including `$` for nested classes. Recheck the Runtime's WasmGC
field workaround when changing compiler versions.

The Web-only non-transitive `gdx-box2d-gwt:1.14.2` binary provides the
Java Box2D implementation used by TeaVM. It does not invoke the GWT
compiler. Desktop and Android use native Box2D. The Java 21 compiler
produces class files for D8. Android still supports API 21 with core library
desugaring. Check actual device API availability in shared code. Avoid
`List.getFirst()` and `List.reversed()` on that Android baseline.

</details>

<details>
<summary>Migrating a GWT deployment</summary>

The `:html` project and GWT source modules have been removed. This breaks
builds that depend on the GWT compiler or the old module descriptors.

| Previous task | Current workflow |
| --- | --- |
| `:html:gwtCompile` or `:html:dist` | Run `:teavm:webDist` and serve the contents of `teavm/build/dist/web/`. |
| `:html:distZip` | Archive the contents of the combined site with `index.html` at the ZIP root. |
| `:html:superDev` | GWT Super Dev Mode is gone. Rebuild and reload the site to test changes. |

To package the site on Windows after `:teavm:webDist`, run this from the game root.

```powershell
Compress-Archive -Path .\teavm\build\dist\web\* -DestinationPath .\teavm\build\dist\enchanted-forest-web.zip
```

</details>

## Links

- [Pixscape website](https://pixscape.games/)
- [Pixscape Studio Free 0.5.0](https://github.com/pixscapegames/pixscape-studio-free/releases/tag/v0.5.0)
- [Pixscape Runtime](https://github.com/pixscapegames/pixscape-runtime)
