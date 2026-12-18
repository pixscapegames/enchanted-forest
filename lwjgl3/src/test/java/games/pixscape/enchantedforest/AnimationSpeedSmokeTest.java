package games.pixscape.enchantedforest;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.OrthographicCamera;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.component.spatial.SpatialFootprintComponent;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.loading.SceneLoadHandle;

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
        loading = engine.beginLoadScene(EnchantedForestGame.SCENE);
    }

    @Override public void render() {
        loading.update();
        if (loading.isFailed()) throw new IllegalStateException("Scene failed", loading.failure());
        if (!loading.isReady()) return;
        MageController mage = new MageController(engine);
        EntityRef actor = engine.api().entities().requireName("mage");
        ForestCamera camera = new ForestCamera(engine, engine.getCamera(), mage.transform());
        float rate = AnimationSpeed.MAGE;
        float x = mage.transform().x();
        mage.update(.125f / rate, MageLocomotion.RIGHT);
        near(mage.transform().x() - x, 30, "mage stride");
        near(actor.animation().fps(), engine.getAnimationRegistry().getByName("mage_right").fps() * rate, "walk fps");
        float release = MageEffects.RELEASE_FRAME / engine.getAnimationRegistry().getByName("mage_spell").fps();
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
        near(flyer.animation().fps(), engine.getAnimationRegistry().getByName("flying_creature").fps()
            * AnimationSpeed.FLYING_CREATURES, "wing fps");
        x = flying.flight.x;
        float y = flying.flight.y;
        flying.update(.1f / AnimationSpeed.FLYING_CREATURES);
        near((float) Math.hypot(flying.flight.x - x, flying.flight.y - y), .1f * flying.flight.speed, "flight speed");
        mage.dispose();
        System.out.println("Animation speed checks passed for mage " + rate + ", monsters "
            + AnimationSpeed.MONSTERS + ", flying creatures " + AnimationSpeed.FLYING_CREATURES);
        Gdx.app.exit();
    }

    private static void near(float actual, float expected, String message) {
        if (!(Math.abs(actual - expected) < .001f))
            throw new AssertionError(message + ": expected " + expected + ", got " + actual);
    }

    @Override public void dispose() { engine.dispose(); }
}
