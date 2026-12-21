package games.pixscape.enchantedforest.forest;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.OrthographicCamera;
import games.pixscape.enchantedforest.forest.animation.AnimationSpeed;
import games.pixscape.enchantedforest.forest.flight.FlightChecks;
import games.pixscape.enchantedforest.forest.mage.MageController;
import games.pixscape.enchantedforest.forest.mage.MageTestDriver;
import games.pixscape.enchantedforest.forest.monsters.MonsterChecks;
import games.pixscape.enchantedforest.forest.terrain.ForestBounds;
import games.pixscape.enchantedforest.forest.view.ForestCamera;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.component.AssetRefComponent;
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
        ForestBounds terrain = ForestBounds.fromGround(engine);
        MageController mage = new MageController(engine, terrain);
        EntityRef actor = engine.api().entities().requireName("mage");
        ForestCamera camera = new ForestCamera(terrain, engine.getCamera(), mage.transform());
        float rate = AnimationSpeed.mage();
        float x = mage.transform().x();
        MageTestDriver.stepMage(mage, .125f / rate, MageTestDriver.right());
        near(mage.transform().x() - x, 30, "mage stride");
        near(actor.animation().fps(), engine.api().animations().definition("mage_right").fps() * rate, "walk fps");
        float release = MageTestDriver.releaseFrame() / engine.api().animations().definition("mage_spell").fps();
        MageTestDriver.stepMage(mage, .99f * release / rate, 0, MageTestDriver.spell());
        near(MageTestDriver.emissions(mage), 0, "no early lightning");
        MageTestDriver.stepMage(mage, .02f * release / rate, 0);
        engine.update(.02f * release / rate);
        engine.render();
        near(MageTestDriver.emissions(mage), 1, "lightning emitted");
        near(actor.animation().frame(), MageTestDriver.releaseFrame(), "lightning matches hand frame");
        MageTestDriver.stepMage(mage, 2f / rate, 0);
        MageTestDriver.stepMage(mage, 1f, 0, MageTestDriver.chant());
        near(actor.animation().stateTime(), rate, "incantation playback");
        MageTestDriver.stepMage(mage, 4.5f, 0);
        near(mage.incantationStep(), 4, "five-second immobilization");
        MageTestDriver.stepMage(mage, 0, 0);

        camera.follow();
        MonsterChecks.checkSpeed(engine, mage, actor, terrain);
        FlightChecks.checkSpeed(engine, terrain);
        mage.dispose();
        checkElfDance();
        System.out.println("Animation speed checks passed for mage " + rate + ", monsters "
            + AnimationSpeed.monsters() + ", flying creatures " + AnimationSpeed.flyingCreatures());
        Gdx.app.exit();
    }

    private void checkElfDance() {
        EntityRef duo = engine.api().entities().requireName("elfes");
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
