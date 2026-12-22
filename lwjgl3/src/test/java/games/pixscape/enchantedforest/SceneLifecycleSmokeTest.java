package games.pixscape.enchantedforest;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.InputMultiplexer;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.sun.management.ThreadMXBean;
import games.pixscape.enchantedforest.forest.ForestScene;
import games.pixscape.enchantedforest.forest.ForestTestSupport;
import games.pixscape.enchantedforest.forest.loot.LootChecks;
import games.pixscape.enchantedforest.forest.loot.LootController;
import games.pixscape.enchantedforest.forest.loot.LootSystem;
import games.pixscape.enchantedforest.forest.mage.MageInput;
import games.pixscape.enchantedforest.forest.mage.MagePose;
import games.pixscape.enchantedforest.forest.mage.MageTestDriver;
import games.pixscape.enchantedforest.scene.GameProgress;
import games.pixscape.enchantedforest.scene.GameScene;
import games.pixscape.enchantedforest.scene.SceneDirector;
import games.pixscape.runtime.api.CoordinatesAPI;
import games.pixscape.runtime.api.TiledLayerFacade;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.loading.SceneLoadHandle;

import java.lang.management.ManagementFactory;

/** Drives the actual application and reuses the export for a second, test-only destination. */
public final class SceneLifecycleSmokeTest extends EnchantedForestGame {
    private final InputProcessor previous = new InputAdapter();
    private FileHandle fixture;
    private GameScene visit;
    private SceneLoadHandle load;
    private float presentedDelta;
    private ThreadMXBean allocations;
    private long thread, start, gameBytes;

    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setWindowedMode(960, 540);
        config.setInitialVisible(false);
        config.disableAudio(true);
        config.useVsync(false);
        config.setOpenGLEmulation(Lwjgl3ApplicationConfiguration.GLEmulation.GL30, 3, 2);
        new Lwjgl3Application(new SceneLifecycleSmokeTest(), config);
    }

    @Override FileHandle projectRoot() {
        // Only the private export is ever edited, including when launched from the IDE.
        fixture = FileHandle.tempDirectory("forest-hud");
        Gdx.files.local(PixscapeEngine.RUNTIME_DIR_NAME).copyTo(fixture);
        return fixture;
    }

    @Override public void dispose() {
        try {
            super.dispose();
        } finally {
            if (fixture != null) fixture.deleteDirectory();
        }
    }

    @Override public SceneLoadHandle begin(GameScene next, int width, int height) {
        visit = next;
        load = super.begin(next, width, height);
        return load;
    }

    @Override public void present(float seconds) {
        if (allocations != null) gameBytes = allocations.getThreadAllocatedBytes(thread) - start;
        presentedDelta = seconds;
        super.present(seconds);
    }

    @Override public void render() {
        Gdx.input.setInputProcessor(previous);
        try {
            pause();
            setInputFocused(false);
            finishLoad();
            resume();
            super.render();
            check(presentedDelta == 0, "resuming without focus must keep the game suspended");
            setInputFocused(true);
            checkEarlyCamera();
            checkFrameAllocations();
            collectRewards();
            for (int i = 0; i < 5; i++) roundTrip(i);
            checkGesture();
            checkFailureAndRetry();
            checkCounters();
            checkHudRequirements();
            checkPartialCollection();
            checkInterruptedLoad();
            System.out.println("SceneLifecycleSmokeTest passed: five round trips, retry and interrupted load");
        } finally {
            Gdx.app.exit();
        }
    }

    private void finishLoad() {
        presentedDelta = -1;
        super.render();
        check(!load.isReady() && presentedDelta == -1, "no presentation while loading");
        resize(800, 450);
        resize(960, 540);
        resize(0, 0);
        for (int i = 0; i < 10000 && !load.isReady() && scenes.failure() == null; i++) super.render();
        if (scenes.failure() != null) throw new AssertionError(scenes.failure());
        check(load.isReady() && presentedDelta == 0, "first frame after READY");
        check(engine.getCamera().viewportWidth == 960 && engine.getCamera().viewportHeight == 540,
            "latest valid size");
    }

    private void checkEarlyCamera() {
        MagePose mage = MageTestDriver.poseOf(engine);
        float startX = mage.x(), startY = mage.y();
        OrthographicCamera view = engine.getCamera();
        int ground = engine.api().entities().requireName("Sol").entityId();
        TiledLayerFacade layer = engine.api().tiled().requireEntityId(ground).layer();
        float x = layer.tileToWorldX(0, 0) + layer.width() * layer.tileWidth() * .5f;
        float y = layer.tileToWorldY(0, 0) + layer.height() * layer.tileHeight() * .5f;
        Object elves = read(visit, "elves");
        Rectangle sampled = (Rectangle) read(elves, "visibleArea");
        int oak = engine.api().entities().requireName("vieux_chene").renderOrder().layerIndex();
        Rectangle expected = new Rectangle();
        for (int sign : new int[]{1, -1}) {
            float goalX = x + sign * 300, goalY = y - sign * 200;
            MageTestDriver.placeAt(mage, goalX, goalY);
            check(view.position.x != goalX, "the jump must change the frame");
            visit.update(0, false);
            check(view.position.x == goalX && view.position.y == goalY, "current root before engine.update");
            engine.api().layers().visibleBounds(oak, expected);
            check(sampled.equals(expected), "the elves already saw the new camera");
            present(0);
            check(view.position.x == goalX && view.position.y == goalY, "render keeps the early frame");
        }
        MageTestDriver.placeAt(mage, startX, startY);
        scenes.frame(0, false);
    }

    private void collectRewards() {
        LootSystem loot = engine.system(LootSystem.class);
        MagePose mage = MageTestDriver.poseOf(engine);
        Vector2 feet = new Vector2(mage.groundX(), mage.groundY());
        loot.giveElfGift(feet, feet, feet, .03f);
        loot.dropGold(feet.x, feet.y);
        for (int i = 0; i < 6; i++) loot.update(1);
        scenes.frame(0, true);
        checkCounters();
    }

    private void checkCounters() {
        check(engine.system(LootSystem.class).elfGiftGiven(), "one gift per game");
        check("20".contentEquals(engine.getActiveHud().label("label-1").getText()), "gold retained");
        check("20".contentEquals(engine.getActiveHud().label("label-2").getText()), "diamonds retained");
    }

    private InputProcessor checkGesture() {
        // Exercise the same touch wiring on Desktop without emulating an Android backend.
        attachTouch((ForestScene) visit);
        InputMultiplexer input = (InputMultiplexer) Gdx.input.getInputProcessor();
        check(input.size() == 3 && input.getProcessors().get(0) == previous
            && input.getProcessors().get(1) == engine.getHudInputProcessor(), "previous, HUD, gesture");
        InputProcessor gesture = input.getProcessors().get(2);
        check(MageTestDriver.direction(gesture) == 0 && MageTestDriver.action(gesture) == 0,
            "new visit has no pending gesture");
        Stage hud = engine.getActiveHud().label("label-1").getStage();
        InputListener widget = new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                return true;
            }
        };
        hud.addCaptureListener(widget);
        check(input.touchDown(480, 270, 0, Input.Buttons.LEFT), "HUD accepts touch");
        input.touchUp(480, 270, 0, Input.Buttons.LEFT);
        hud.removeCaptureListener(widget);
        check(MageTestDriver.action(gesture) == 0, "HUD tap never reaches mage");
        check(input.touchDown(480, 270, 0, Input.Buttons.LEFT), "gesture accepted");
        input.touchUp(480, 270, 0, Input.Buttons.LEFT);
        check(MageTestDriver.action(gesture) == MageTestDriver.spell()
            && MageTestDriver.action(gesture) == 0, "exactly one spell");
        input.touchDown(480, 270, 0, Input.Buttons.LEFT);
        input.touchUp(480, 270, 0, Input.Buttons.LEFT);
        setInputFocused(false);
        setInputFocused(true);
        check(MageTestDriver.action(gesture) == 0, "focus loss clears a pending tap");
        scenes.frame(0, true); // Release after focus returns.
        MagePose pose = MageTestDriver.poseOf(engine);
        MageTestDriver.placeAt(pose, 180, pose.y());
        scenes.frame(0, true);
        float cameraX = engine.getCamera().position.x;
        float startX = pose.x();
        input.touchDown(480, 270, 0, Input.Buttons.LEFT);
        input.touchDragged(600, 270, 0);
        scenes.frame(.01f, true);
        check(pose.x() > startX && pose.x() < cameraX && engine.getCamera().position.x == cameraX,
            "touch steers the off-center mage while the camera stays at the edge");
        pause();
        resume();
        float stoppedX = pose.x();
        scenes.frame(.01f, true);
        check(pose.x() == stoppedX && MageTestDriver.direction(gesture) == 0, "pause cancels an active drag");
        input.touchUp(600, 270, 0, Input.Buttons.LEFT);
        check(MageTestDriver.action(gesture) == 0, "late release after pause cannot cast");
        return gesture;
    }

    private void roundTrip(int index) {
        checkCounters();
        EntityRef mage = engine.api().entities().requireName("mage");
        CoordinatesAPI departingCoordinates = engine.api().coordinates();
        OrthographicCamera camera = engine.getCamera();
        LootSystem loot = engine.system(LootSystem.class);
        loot.dropGold(100, 100);
        LootController pile = LootChecks.piles(loot).first();
        InputProcessor departing = checkGesture();
        departing.touchDown(480, 270, 0, Input.Buttons.LEFT);
        departing.touchUp(480, 270, 0, Input.Buttons.LEFT);
        InputProcessor expected = index == 4 ? new InputAdapter() : previous;
        if (expected != previous) Gdx.input.setInputProcessor(expected);

        check(scenes.request(new GameScene() {
            @Override public String name() { return ForestTestSupport.sceneName(); }
            @Override public void beforeLoad() {
                check(mage.exists() && pile.isComplete() && LootChecks.piles(loot).size == 0, "release before replacement");
                check(Gdx.input.getInputProcessor() == expected, "restore only our own input binding");
                check(MageTestDriver.action(departing) == 0, "exit drops an unconsumed tap");
            }
            @Override public void enter(SceneDirector director) {
                check(!mage.exists() && engine.getCamera() != camera, "old actor and camera retired");
                Vector2 out = new Vector2(17, 29);
                check(!mage.spatial().center(out) && out.equals(new Vector2(17, 29)), "retired feet leave output intact");
                check(engine.api().coordinates() != departingCoordinates, "new visit owns its conversions");
                try {
                    departingCoordinates.hudToScreen(0, 0, out);
                    throw new AssertionError("retired coordinates must reject the new stage");
                } catch (IllegalStateException expectedFailure) {
                    check(out.x == 17 && out.y == 29, "stale conversion preserved output");
                }
                check(engine.system(LootSystem.class) == null, "forest hook removed");
            }
        }), "request test destination");
        finishLoad();
        Gdx.input.setInputProcessor(previous);
        requestForest();
        finishLoad();
        check(!mage.exists() && engine.api().entities().requireName("mage").exists(), "fresh actor binding");
        check(loot != engine.system(LootSystem.class), "fresh loot system");
    }

    private void checkPartialCollection() {
        GameProgress progress = new GameProgress();
        check(scenes.request(new ForestScene(engine, progress)), "start a fresh playthrough");
        finishLoad();
        LootSystem old = engine.system(LootSystem.class);
        MagePose mage = MageTestDriver.poseOf(engine);
        Vector2 feet = new Vector2(mage.groundX(), mage.groundY());
        old.giveElfGift(feet, feet, feet, 0);
        old.dropGold(feet.x, feet.y);
        LootController gems = LootChecks.piles(old).first(), gold = LootChecks.piles(old).peek();
        old.update(.01f);
        old.update(2);
        check(progress.elfGiftGiven() && progress.gold() == 0 && progress.diamonds() == 0,
            "throwing and reserving are not credits");
        old.update(.68f);
        check(progress.gold() == 2 && progress.diamonds() == 2, "two items per counter before departure");

        check(scenes.request(new ForestScene(engine, progress)), "return to the forest");
        finishLoad();
        LootSystem fresh = engine.system(LootSystem.class);
        check(fresh != old && LootChecks.piles(old).size == 0 && gems.isComplete() && gold.isComplete(),
            "old flights retired on exit");
        old.dropGold(feet.x, feet.y);
        old.update(2);
        LootChecks.advanceRetired(gems);
        LootChecks.advanceRetired(gold);
        fresh.giveElfGift(feet, feet, feet, 0);
        fresh.update(2);
        scenes.frame(0, true);
        check(fresh.elfGiftGiven() && LootChecks.piles(fresh).size == 0 && LootChecks.piles(old).size == 0,
            "a return cannot reissue the gift or reactivate old loot");
        check(progress.gold() == 2 && progress.diamonds() == 2
            && "2".contentEquals(engine.getActiveHud().label("label-1").getText())
            && "2".contentEquals(engine.getActiveHud().label("label-2").getText()),
            "only arrivals survive the visit");
    }

    private void checkFrameAllocations() {
        ThreadMXBean bean = ManagementFactory.getPlatformMXBean(ThreadMXBean.class);
        if (bean == null || !bean.isThreadAllocatedMemorySupported()) return;
        allocations = bean;
        allocations.setThreadAllocatedMemoryEnabled(true);
        thread = Thread.currentThread().getId();
        int empty = 0;
        // Stop before the first timed spawn. Sample at present(), ahead of engine update/render.
        for (int i = 0; i < 220; i++) {
            start = allocations.getThreadAllocatedBytes(thread);
            scenes.frame(1f / 60, true);
            if (i >= 120 && gameBytes == 0) empty++;
        }
        allocations = null;
        System.out.println("Director and forest: " + empty + "/100 idle frames at zero bytes");
        check(empty >= 95, "recurring allocation in active gameplay");
    }

    private void checkHudRequirements() {
        var meta = engine.config().getSceneMeta(ForestTestSupport.sceneName());
        String screen = meta.defaultHudScreenId;
        check("hud/game".equals(screen), "Murmures declares its game HUD");
        meta.defaultHudScreenId = null;
        expectRejectedEntry("hud/game");
        check(engine.getActiveHud() == null, "no default means a valid scene without a HUD");
        meta.defaultHudScreenId = screen;

        FileHandle document = fixture.child(PixscapeEngine.RUNTIME_DIR_NAME).child("hud/game.json");
        String original = document.readString("UTF-8");
        document.writeString(original.replace("\"label-1\"", "\"missing-gold\""), false, "UTF-8");
        expectRejectedEntry("label-1");
        check(engine.getActiveHud().actor("label-1") == null, "valid tree without the gold label");

        document.writeString(original.replace("\"progress-bar-1\"", "\"other-bar\"")
            .replace("\"image-1\"", "\"progress-bar-1\""), false, "UTF-8");
        expectRejectedEntry("progress-bar-1");
        check(engine.getActiveHud().image("progress-bar-1") != null, "valid tree with an image instead of life");
        document.writeString(original, false, "UTF-8");
        requestForest();
        finishLoad();
        checkCounters();
        check(engine.getActiveHud().progressBar("progress-bar-1").getValue() == 100,
            "restored screen shows the new mage's health");
        System.out.println("HUD contract passed: omitted default, missing label, wrong bar and retry");
    }

    private void expectRejectedEntry(String detail) {
        requestForest();
        presentedDelta = -1;
        for (int i = 0; i < 10000 && scenes.failure() == null; i++) {
            super.render();
            if (presentedDelta >= 0) break;
        }
        check(load.isReady() && !load.isFailed(), "the Runtime accepts the scene for " + detail);
        Throwable failure = scenes.failure();
        check(failure != null && failure.getMessage().contains("Murmures")
            && failure.getMessage().contains("hud/game") && failure.getMessage().contains(detail),
            "missing entry diagnostic for " + detail + ": " + failure);
        check(presentedDelta == -1 && Gdx.input.getInputProcessor() == previous, "failed entry stays detached");
        check(read(visit, "hud") == null && read(visit, "monsters") == null && read(visit, "mage") == null,
            "partial forest acquisition released");
        super.render();
        check(scenes.failure() == failure && presentedDelta == -1, "error view stays available without simulation");
    }

    private void checkFailureAndRetry() {
        IllegalStateException expected = new IllegalStateException("Intentional World configuration failure");
        check(scenes.request(new GameScene() {
            @Override public String name() { return ForestTestSupport.sceneName(); }
            @Override public void enter(SceneDirector director) { throw new AssertionError("failed handle entered"); }
            @Override public void beforeLoad() {
                engine.setPreRenderSystemCustomizer(builder -> { throw expected; });
            }
        }), "request failing visit");
        presentedDelta = -1;
        for (int i = 0; i < 10000 && scenes.failure() == null; i++) super.render();
        check(load.isFailed() && scenes.failure() == expected, "real handle reports the failure");
        check(presentedDelta == -1 && Gdx.input.getInputProcessor() == previous, "failed visit stays detached");
        requestForest();
        finishLoad();
    }

    private void checkInterruptedLoad() {
        requestForest();
        super.render();
        check(!load.isReady() && !load.isFailed(), "load in progress");
        super.dispose();
        check(load.isFailed() && load.failure() != null, "engine disposal interrupts load");
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }

    private void attachTouch(ForestScene scene) {
        ((MageInput) read(scene, "input")).attachTouch(engine.getHudInputProcessor());
    }

    private static Object read(Object object, String name) {
        try {
            java.lang.reflect.Field field = object.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(object);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }
}
