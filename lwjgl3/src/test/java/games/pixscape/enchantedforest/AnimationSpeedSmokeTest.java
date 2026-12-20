package games.pixscape.enchantedforest;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.OrthographicCamera;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.component.AssetRefComponent;
import games.pixscape.runtime.component.spatial.SpatialFootprintComponent;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.loading.SceneLoadHandle;
import java.util.Random;

/** Checks the configured rates against real clips, independently of the default balance. */
public final class AnimationSpeedSmokeTest extends ApplicationAdapter {
    private PixscapeEngine engine;
    private SceneLoadHandle loading;

    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setInitialVisible(false);
        config.setWindowedMode(1280, 720);
        config.setOpenGLEmulation(Lwjgl3ApplicationConfiguration.GLEmulation.GL30, 3, 2);
        new Lwjgl3Application(new AnimationSpeedSmokeTest(), config);
    }

    @Override public void create() {
        engine = new PixscapeEngine().setWorldCamera(new OrthographicCamera(1280, 720));
        engine.loadProject(Gdx.files.internal("."));
        loading = engine.beginLoadScene(ForestScene.NAME);
    }

    @Override public void render() {
        loading.update();
        if (loading.isFailed()) throw new IllegalStateException("Scene failed", loading.failure());
        if (!loading.isReady()) return;
        MageController mage = new MageController(engine);
        EntityRef actor = engine.api().entities().requireName("mage");
        ForestCamera camera = new ForestCamera(ForestBounds.fromGround(engine), engine.getCamera(), mage.transform());
        float rate = AnimationSpeed.MAGE;
        float x = mage.transform().x();
        mage.update(.125f / rate, MageLocomotion.RIGHT);
        near(mage.transform().x() - x, 30, "mage stride");
        near(actor.animation().fps(), engine.api().animations().definition("mage_right").fps() * rate, "walk fps");
        float release = MageEffects.RELEASE_FRAME / engine.api().animations().definition("mage_spell").fps();
        mage.update(.99f * release / rate, 0, MageActions.SPELL);
        near(mage.effects().totalEmissions, 0, "no early lightning");
        mage.update(.02f * release / rate, 0);
        engine.update(.02f * release / rate);
        engine.render();
        near(mage.effects().totalEmissions, 1, "lightning emitted");
        near(actor.animation().frame(), MageEffects.RELEASE_FRAME, "lightning matches hand frame");
        mage.update(2f / rate, 0);
        mage.update(1f, 0, MageActions.INCANTATION);
        near(actor.animation().stateTime(), rate, "incantation playback");
        mage.update(4.5f, 0);
        near(mage.incantationStep(), 4, "five-second immobilization");
        mage.update(0, 0);

        camera.follow();
        MonsterController enemy = new MonsterController(engine, mage, camera.bounds);
        enemy.update(MonsterBrain.SPAWN_DELAY - .01f);
        near(enemy.spawnCount, 0, "spawn timer");
        enemy.update(.02f);
        near(enemy.spawnCount, 1, "spawn after four seconds");
        SpatialFootprintComponent foot = engine.getWorld().getMapper(SpatialFootprintComponent.class).get(actor.entityId());
        enemy.brain.x = mage.transform().x() + foot.localOffsetXPx + 450;
        enemy.brain.y = mage.transform().y() + foot.localOffsetYPx;
        enemy.update(2f / AnimationSpeed.MONSTERS);
        enemy.update(.25f / AnimationSpeed.MONSTERS);
        near(enemy.brain.movedX, -MonsterBrain.SPEED * .25f, "monster stride");
        near(enemy.visual().animation().stateTime(), .25f, "monster playback");
        enemy.dispose();

        FlyingCreatureController flying = FlyingCreatureController.createAll(engine, camera.bounds, 42)[0];
        EntityRef flyer = engine.api().entities().requireName("flying_creature_1");
        near(flyer.animation().fps(), engine.api().animations().definition("flying_creature").fps()
            * AnimationSpeed.FLYING_CREATURES, "wing fps");
        x = flying.flight.x;
        float y = flying.flight.y;
        flying.update(.1f / AnimationSpeed.FLYING_CREATURES);
        near((float) Math.hypot(flying.flight.x - x, flying.flight.y - y), .1f * flying.flight.speed(), "flight speed");
        mage.dispose();
        checkElfDance();
        System.out.println("Animation speed checks passed for mage " + rate + ", monsters "
            + AnimationSpeed.MONSTERS + ", flying creatures " + AnimationSpeed.FLYING_CREATURES);
        Gdx.app.exit();
    }

    private void checkElfDance() {
        EntityRef duo = ElfDance.duo(engine);
        AssetRefComponent asset = engine.getWorld().getMapper(AssetRefComponent.class).get(duo.entityId());
        int jig = engine.api().animations().definition("duo_gigue").assetId();
        int sway = engine.api().animations().definition("duo_balancier").assetId();
        float fps = duo.animation().fps();
        ElfDance dance = new ElfDance(duo.animation(), new Random(0));
        int previous = -1, repeats = 0;
        boolean repeated = false;
        for (int i = 0; i < 10; i++) {
            dance.update(.5f / fps);
            engine.update(.5f / fps);
            engine.render();
            int current = asset.assetId;
            if (current != jig && current != sway) throw new AssertionError("Unexpected dance");
            if (current == previous && repeated) throw new AssertionError("Three identical dances");
            repeated = current == previous;
            if (repeated) repeats++;
            previous = current;
            near(duo.animation().fps(), fps, "scene tempo");
            near(duo.animation().frame(), 0, "dance starts at first frame");
            dance.update(16f / fps);
            engine.update(16f / fps);
            engine.render();
            near(duo.animation().frame(), 15, "dance plays through final frame");
            dance.update(0);
            if (asset.assetId != current || !duo.animation().isFinished())
                throw new AssertionError("Dance changed early or during pause");
        }
        if (repeats == 0) throw new AssertionError("Expected occasional repeat");
        System.out.println("Elf dances: 10 cycles at " + fps + " fps, " + repeats + " repeats");
    }

    private static void near(float actual, float expected, String message) {
        if (!(Math.abs(actual - expected) < .001f))
            throw new AssertionError(message + ": expected " + expected + ", got " + actual);
    }

    @Override public void dispose() { engine.dispose(); }
}
