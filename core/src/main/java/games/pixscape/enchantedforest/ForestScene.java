package games.pixscape.enchantedforest;

import com.badlogic.gdx.Application.ApplicationType;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputMultiplexer;
import com.badlogic.gdx.InputProcessor;
import games.pixscape.runtime.engine.PixscapeEngine;

import java.util.Random;

/** One visit to Murmures. The engine owns the World and its systems. */
final class ForestScene implements GameScene {
    static final String NAME = "Murmures";
    private final PixscapeEngine engine;
    private final GameProgress progress;
    private final MageInput input = new MageInput();
    private MageController mage;
    private ForestCamera camera;
    private FlyingCreatureController[] flyingCreatures;
    private MonsterGroup monsters;
    private GameHud hud;
    private GoldLootSystem loot;
    private ElfAppearanceController elves;
    private MageTouchInput touch;
    private InputMultiplexer androidInput;
    private InputProcessor previousInput;

    ForestScene(PixscapeEngine engine, GameProgress progress) {
        this.engine = engine;
        this.progress = progress;
    }

    @Override public String name() { return NAME; }

    @Override public void beforeLoad() {
        engine.getCamera().zoom = ForestBounds.CAMERA_ZOOM;
        engine.getCamera().update();
        GoldLootSystem.configureWorld(engine);
    }

    @Override public void enter(SceneDirector scenes) {
        populate(new Random().nextLong(), new Random());
        if (Gdx.app.getType() == ApplicationType.Android) attachTouchInput();
    }

    void populate(long flightSeed, Random spawns) {
        ForestBounds terrain = ForestBounds.fromGround(engine);
        mage = new MageController(engine, progress, terrain);
        camera = new ForestCamera(terrain, engine.getCamera(), mage.transform());
        flyingCreatures = FlyingCreatureController.createAll(engine, terrain, flightSeed);
        monsters = new MonsterGroup(engine, mage, terrain, spawns);
        hud = new GameHud(engine, mage);
        loot = engine.system(GoldLootSystem.class);
        loot.bind(mage);
        elves = new ElfAppearanceController(engine, mage, loot);
        monsters.setLoot(loot);
    }

    @Override public void update(float seconds, boolean inputEnabled) {
        if (inputEnabled) {
            // Discard pending taps while busy, but keep sampling held keys and steering.
            mage.update(seconds, input.read(touch, mage.canStartAction()));
        }
        camera.follow();
        elves.update(seconds);
        mage.syncEffects();
        monsters.update(seconds);
        loot.updateLoot(seconds);
        hud.update();
        for (FlyingCreatureController creature : flyingCreatures) creature.update(seconds);
    }

    @Override public void resize(int width, int height) {
        camera.resize();
    }

    @Override public void suspend() {
        if (touch != null) touch.reset();
        mage.suspend();
    }

    void attachTouchInput() {
        touch = new MageTouchInput(Gdx.graphics.getDensity(), Gdx.input::getCurrentEventTime);
        previousInput = Gdx.input.getInputProcessor();
        androidInput = new InputMultiplexer();
        if (previousInput != null) androidInput.addProcessor(previousInput);
        androidInput.addProcessor(engine.getHudInputProcessor());
        androidInput.addProcessor(touch);
        Gdx.input.setInputProcessor(androidInput);
    }

    @Override public void exit() {
        if (androidInput != null && Gdx.input.getInputProcessor() == androidInput) {
            Gdx.input.setInputProcessor(previousInput);
        }
        if (touch != null) touch.reset();
        touch = null;
        androidInput = null;
        previousInput = null;
        if (monsters != null) monsters.dispose();
        if (loot != null) loot.cancel();
        if (mage != null) mage.dispose();
    }
}
