# Enchanted Forest

![Enchanted Forest](enchanted-forest.png)

A small game built with **Pixscape Runtime** and **LibGDX**. Explore an enchanted forest as a mage, cast spells against monsters and spiders, and collect their gold.

The project demonstrates animations, particles, camera tracking, spatial depth sorting and a HUD for health and points.

Start with [the scene guide](SCENES.md) to follow one frame, see what survives a return trip and add another destination.

## Android touch controls

| Gesture | Action |
| --- | --- |
| Swipe and hold | Move in one of eight directions. Steer around the starting point and lift your finger to stop. |
| Tap | Cast lightning in the direction the mage is facing horizontally. |
| Double tap near the same spot | Cast an incantation that immobilizes enemies for 5 seconds. |

A single tap waits 250 ms for a possible second tap. A double tap casts only the incantation.

## Keyboard controls

| Key | Action |
| --- | --- |
| Arrow keys | Move the mage |
| B | Strike nearby enemies with the staff once per press, facing left or right |
| Space | Cast lightning |
| Enter | Cast the spinning spell for up to 5 seconds; use the arrow keys to move |
| I | Cast an incantation that immobilizes enemies for 5 seconds |

Walk near a pile of gold to collect it. Each defeated enemy leaves 20 coins, worth 1 point each when they reach the score counter.

## Animation and movement speed

Edit [AnimationSpeed.java](core/src/main/java/games/pixscape/enchantedforest/AnimationSpeed.java) and rebuild.
Use `MAGE = scaled(2f)` to double the mage's speed or `MONSTERS = scaled(0.5f)` to halve the speed of monsters and spiders.
`FLYING_CREATURES` controls flight and wing beats. `GLOBAL` multiplies all three settings.

Each positive multiplier scales movement and clip playback together, including turns, attacks and hit reactions.
Spawn intervals, projectile flight and the five-second rotation and incantation durations stay in real game time.

## Project

The game shares one Java core across **Desktop**, **Android** and
**TeaVM**. Both TeaVM targets run the same `EnchantedForestGame` and load
the exported Murmures scene.

## Local Runtime and browser builds

Use JDK 21 to run Gradle and compile every launcher and the shared core.
Desktop requires a Java 21 or newer runtime, including packaged distributions. The game resolves both Runtime
modules by version through Maven Local. No Runtime checkout is required
to open the game. The version is set by `pixscapeRuntimeVersion` in
`gradle.properties`.

After changing the Runtime, run this command from the **Runtime root**
to publish the common and TeaVM modules with their sources and Javadoc.

```powershell
.\gradlew.bat publishToMavenLocal
```

Then reload the Gradle project in the IDE or run this command from the
**game root** to refresh dependencies and build the Web site.

```powershell
.\gradlew.bat --refresh-dependencies :teavm:webDist
```

### TeaVM on WebGL2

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
require WebGL2. The second also requires WasmGC. The build stages the game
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

### Migrating a GWT deployment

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

The Pixscape Studio project is in the [studio](studio/) directory. Use **Pixscape Studio Free** to edit the scene, then export it to [assets/pixscape-project](assets/pixscape-project/).

## Links

- [Pixscape website](https://pixscape.games/)
- [Pixscape Studio releases](https://github.com/pixscapegames/pixscape-studio-releases)
- [Pixscape Runtime](https://github.com/pixscapegames/pixscape-runtime)
