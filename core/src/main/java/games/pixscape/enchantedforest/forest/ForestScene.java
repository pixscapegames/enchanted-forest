package games.pixscape.enchantedforest.forest;

import com.badlogic.gdx.Application.ApplicationType;
import com.badlogic.gdx.Gdx;
import games.pixscape.enchantedforest.forest.flight.FlyingCreatureController;
import games.pixscape.enchantedforest.forest.loot.LootSystem;
import games.pixscape.enchantedforest.forest.mage.MageController;
import games.pixscape.enchantedforest.forest.mage.MageInput;
import games.pixscape.enchantedforest.forest.monsters.MonsterGroup;
import games.pixscape.enchantedforest.forest.terrain.ForestBounds;
import games.pixscape.enchantedforest.forest.view.ForestCamera;
import games.pixscape.enchantedforest.forest.view.GameHud;
import games.pixscape.enchantedforest.scene.GameProgress;
import games.pixscape.enchantedforest.scene.GameScene;
import games.pixscape.enchantedforest.scene.SceneDirector;
import games.pixscape.runtime.engine.PixscapeEngine;

import java.util.Random;

/** One visit to Murmures. The engine owns the World and its systems. */
public final class ForestScene implements GameScene {
    static final String NAME = "Murmures";
    private final PixscapeEngine engine;
    private final GameProgress progress;
    private final MageInput input = new MageInput();
    private MageController mage;
    private ForestCamera camera;
    private FlyingCreatureController[] flyingCreatures;
    private MonsterGroup monsters;
    private GameHud hud;
    private LootSystem loot;
    private ElfAppearanceController elves;

    public ForestScene(PixscapeEngine engine, GameProgress progress) {
        this.engine = engine;
        this.progress = progress;
    }

    @Override public String name() { return NAME; }

    @Override public void beforeLoad() {
        engine.getCamera().zoom = ForestBounds.cameraZoom();
        engine.getCamera().update();
        LootSystem.configureWorld(engine);
    }

    @Override public void enter(SceneDirector scenes) {
        populate(new Random().nextLong(), new Random());
        if (Gdx.app.getType() == ApplicationType.Android) input.attachTouch(engine.getHudInputProcessor());
    }

    void populate(long flightSeed, Random spawns) {
        ForestBounds terrain = ForestBounds.fromGround(engine);
        mage = new MageController(engine, terrain);
        camera = new ForestCamera(terrain, engine.getCamera(), mage.transform());

        flyingCreatures = FlyingCreatureController.createAll(engine, terrain, flightSeed);
        monsters = new MonsterGroup(engine, mage, terrain, spawns);

        hud = new GameHud(engine, mage, progress);
        loot = engine.system(LootSystem.class);
        loot.bind(mage, progress);
        monsters.setLoot(loot);
        elves = new ElfAppearanceController(engine, mage, loot);
    }

    @Override public void update(float seconds, boolean inputEnabled) {
        if (inputEnabled) input.updateMage(mage, seconds);
        camera.follow();
        elves.update(seconds);
        mage.syncEffects();
        monsters.update(seconds);

        // Both sources have deposited their loot. Credit arrivals before refreshing the HUD.
        loot.update(seconds);
        hud.update();
        for (FlyingCreatureController creature : flyingCreatures) creature.update(seconds);
    }

    @Override public void resize(int width, int height) {
        camera.resize();
    }

    @Override public void suspend() {
        input.resetTouch();
        mage.suspend();
    }

    @Override public void exit() {
        input.detachTouch();
        if (monsters != null) monsters.dispose();
        if (loot != null) loot.cancel();
        if (mage != null) mage.dispose();
    }
}
