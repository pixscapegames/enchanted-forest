package games.pixscape.enchantedforest;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.utils.GdxRuntimeException;
import com.badlogic.gdx.utils.ScreenUtils;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.loading.SceneLoadHandle;

/** {@link com.badlogic.gdx.ApplicationListener} implementation shared by all platforms. */
public class EnchantedForestGame extends ApplicationAdapter {
    private PixscapeEngine engine;
    private OrthographicCamera camera;
    private SceneLoadHandle loading;
    private boolean ready;
    private MageController mage;
    private ForestCamera forestCamera;
    private FlyingCreatureController[] flyingCreatures;
    private MonsterGroup monster;
    private GameHud hud;
    private GoldLootSystem loot;
    private boolean paused;
    private boolean inputFocused = true;

    @Override
    public void create() {
        if (Gdx.gl30 == null) throw new GdxRuntimeException("Pixscape requires GL30 / WebGL2.");
        camera = new OrthographicCamera();
        engine = new PixscapeEngine().setWorldCamera(camera);
        engine.setPreRenderSystemCustomizer(builder -> builder.with(new GoldLootSystem(engine)));
        FileHandle project = Gdx.files.internal(PixscapeEngine.RUNTIME_DIR_NAME + "/project.json");
        engine.loadProject(project.parent().parent());
        resize(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        // Allow browser asset requests to complete between frames.
        loading = engine.beginLoadScene("main");
        Gdx.app.log("EnchantedForest", "GL: " + Gdx.gl.glGetString(com.badlogic.gdx.graphics.GL20.GL_VERSION));
    }

    @Override
    public void render() {
        ScreenUtils.clear(0.035f, 0.065f, 0.055f, 1f);
        boolean activatedThisFrame = false;
        if (!ready) {
            loading.update();
            if (loading.isFailed()) throw new GdxRuntimeException("Could not load Pixscape scene main", loading.failure());
            if (!loading.isReady()) return;
            mage = new MageController(engine);
            forestCamera = new ForestCamera(engine, camera, mage.transform());
            flyingCreatures = FlyingCreatureController.createAll(engine, forestCamera.bounds);
            monster = new MonsterGroup(engine, mage, forestCamera.bounds);
            hud = new GameHud(engine, mage);
            loot = engine.getWorld().getSystem(GoldLootSystem.class);
            loot.bind(mage);
            monster.setLoot(loot);
            if (paused || !inputFocused) mage.suspend();
            ready = true;
            activatedThisFrame = true;
            Gdx.app.log("EnchantedForest", "Pixscape scene main READY");
        }
        // The frame that publishes READY still includes loading work, not active play time.
        float delta = activatedThisFrame || paused || !inputFocused ? 0f : Gdx.graphics.getDeltaTime();
        if (!paused && inputFocused) mage.update(delta);
        forestCamera.follow();
        mage.syncEffects();
        monster.update(delta);
        loot.updateLoot(delta);
        hud.update();
        for (FlyingCreatureController creature : flyingCreatures) creature.update(delta);
        engine.update(delta);
        engine.render();
        loot.drawHud();
    }

    /** Desktop/browser focus hook; never replaces the existing UI InputProcessor. */
    public void setInputFocused(boolean focused) {
        inputFocused = focused;
        if (!focused && mage != null) mage.suspend();
    }

    @Override
    public void pause() {
        paused = true;
        if (mage != null) mage.suspend();
    }

    @Override
    public void resume() { paused = false; }

    @Override
    public void resize(int width, int height) {
        if (engine == null || width <= 0 || height <= 0) return;
        engine.resize(width, height);
        if (forestCamera != null) {
            forestCamera.resize();
        } else {
            camera.zoom = ForestBounds.CAMERA_ZOOM;
            camera.update();
        }
        Gdx.app.log("EnchantedForest", "Resize " + width + "x" + height);
    }

    @Override
    public void dispose() {
        if (monster != null) monster.dispose();
        if (loot != null) loot.cancel();
        if (mage != null) mage.dispose();
        if (engine != null) engine.dispose();
    }
}
