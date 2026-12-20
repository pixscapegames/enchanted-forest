package games.pixscape.enchantedforest;

import com.badlogic.gdx.Application.ApplicationType;
import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputMultiplexer;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.utils.GdxRuntimeException;
import com.badlogic.gdx.utils.ScreenUtils;
import games.pixscape.runtime.api.AnimationDefinition;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.loading.SceneLoadHandle;

/** {@link com.badlogic.gdx.ApplicationListener} implementation shared by all platforms. */
public class EnchantedForestGame extends ApplicationAdapter {
    static final String SCENE = "Murmures";
    private PixscapeEngine engine;
    private OrthographicCamera camera;
    private SceneLoadHandle loading;
    private boolean ready;
    private MageController mage;
    private MageTouchInput touch;
    private InputMultiplexer androidInput;
    private InputProcessor previousInput;
    private ForestCamera forestCamera;
    private FlyingCreatureController[] flyingCreatures;
    private ElfAppearanceController elves;
    private MonsterGroup monster;
    private GameHud hud;
    private GoldLootSystem loot;
    private boolean paused;
    private boolean inputFocused = true;

    static AnimationDefinition requireAnimation(PixscapeEngine engine, String asset) {
        AnimationDefinition def;
        try {
            def = engine.api().animations().definition(asset);
        } catch (IllegalArgumentException missing) {
            throw new IllegalStateException("Missing animation: " + asset, missing);
        }
        if (!(def.fps() > 0) || def.defaultClipInfo() == null) {
            throw new IllegalStateException("Invalid animation clip: " + asset + "/" + def.currentClip());
        }
        return def;
    }

    static void configureReserves(PixscapeEngine engine) {
        // A stopped trail can still fade while the next dash starts.
        engine.prepareParticlePool(MageEffects.TRAIL, 2).setVfxReserve(4096);
    }

    @Override
    public void create() {
        if (Gdx.gl30 == null) throw new GdxRuntimeException("Pixscape requires GL30 / WebGL2.");
        camera = new OrthographicCamera();
        engine = new PixscapeEngine().setWorldCamera(camera);
        engine.setPreRenderSystemCustomizer(builder -> builder.with(new GoldLootSystem(engine)));
        FileHandle project = Gdx.files.internal(PixscapeEngine.RUNTIME_DIR_NAME + "/project.json");
        configureReserves(engine);
        engine.loadProject(project.parent().parent());
        resize(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        // Allow browser asset requests to complete between frames.
        loading = engine.beginLoadScene(SCENE);
        Gdx.app.log("EnchantedForest", "GL: " + Gdx.gl.glGetString(com.badlogic.gdx.graphics.GL20.GL_VERSION));
    }

    @Override
    public void render() {
        ScreenUtils.clear(0.035f, 0.065f, 0.055f, 1f);
        boolean activatedThisFrame = false;
        if (!ready) {
            loading.update();
            if (loading.isFailed()) throw new GdxRuntimeException("Could not load Pixscape scene " + SCENE, loading.failure());
            if (!loading.isReady()) return;
            mage = new MageController(engine);
            forestCamera = new ForestCamera(engine, camera, mage.transform());
            flyingCreatures = FlyingCreatureController.createAll(engine, forestCamera.bounds);
            monster = new MonsterGroup(engine, mage, forestCamera.bounds);
            hud = new GameHud(engine, mage);
            loot = engine.system(GoldLootSystem.class);
            loot.bind(mage);
            elves = new ElfAppearanceController(engine, mage, loot);
            monster.setLoot(loot);
            if (Gdx.app.getType() == ApplicationType.Android) {
                touch = new MageTouchInput(Gdx.graphics.getDensity(), Gdx.input::getCurrentEventTime);
                previousInput = Gdx.input.getInputProcessor();
                androidInput = new InputMultiplexer();
                if (previousInput != null) androidInput.addProcessor(previousInput);
                androidInput.addProcessor(engine.getHudInputProcessor());
                androidInput.addProcessor(touch);
                Gdx.input.setInputProcessor(androidInput);
            }
            if (paused || !inputFocused) mage.suspend();
            ready = true;
            activatedThisFrame = true;
            Gdx.app.log("EnchantedForest", "Pixscape scene " + SCENE + " READY");
        }
        // The frame that publishes READY still includes loading work, not active play time.
        float delta = activatedThisFrame || paused || !inputFocused ? 0f : Gdx.graphics.getDeltaTime();
        if (!paused && inputFocused) mage.update(delta, touch);
        forestCamera.follow();
        elves.update(delta);
        mage.syncEffects();
        monster.update(delta);
        loot.updateLoot(delta);
        hud.update();
        for (FlyingCreatureController creature : flyingCreatures) creature.update(delta);
        engine.update(delta);
        engine.render();
    }

    /** Desktop/browser focus hook; never replaces the existing UI InputProcessor. */
    public void setInputFocused(boolean focused) {
        inputFocused = focused;
        if (!focused && touch != null) touch.reset();
        if (!focused && mage != null) mage.suspend();
    }

    @Override
    public void pause() {
        paused = true;
        if (touch != null) touch.reset();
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
        if (androidInput != null && Gdx.input.getInputProcessor() == androidInput) {
            Gdx.input.setInputProcessor(previousInput);
        }
        if (monster != null) monster.dispose();
        if (loot != null) loot.cancel();
        if (mage != null) mage.dispose();
        if (engine != null) engine.dispose();
    }
}
