package games.pixscape.enchantedforest;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.InputMultiplexer;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.sun.management.ThreadMXBean;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.loading.SceneLoadHandle;

import java.lang.management.ManagementFactory;

/** Drives the actual application and reuses the export for a second, test-only destination. */
public final class SceneLifecycleSmokeTest extends EnchantedForestGame {
    private final InputProcessor previous = new InputAdapter();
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
            checkFrameAllocations();
            collectRewards();
            for (int i = 0; i < 5; i++) roundTrip(i);
            checkGesture();
            checkFailureAndRetry();
            checkCounters();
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

    private void collectRewards() {
        GoldLootSystem loot = engine.system(GoldLootSystem.class);
        MagePose mage = new MagePose(engine.api().entities().requireName("mage"), ForestBounds.fromGround(engine));
        Vector2 feet = new Vector2(mage.groundX(), mage.groundY());
        loot.giveElfGift(LootKind.DIAMOND, feet, feet, feet, .03f);
        loot.drop(feet.x, feet.y);
        for (int i = 0; i < 6; i++) loot.updateLoot(1);
        scenes.frame(0, true);
        checkCounters();
    }

    private void checkCounters() {
        check(engine.system(GoldLootSystem.class).elfGiftGiven(), "one gift per game");
        check("20".contentEquals(engine.getActiveHud().label("label-1").getText()), "gold retained");
        check("20".contentEquals(engine.getActiveHud().label("label-2").getText()), "diamonds retained");
    }

    private MageTouchInput checkGesture() {
        // Exercise the same touch wiring on Desktop without emulating an Android backend.
        ((ForestScene) visit).attachTouchInput();
        InputMultiplexer input = (InputMultiplexer) Gdx.input.getInputProcessor();
        check(input.size() == 3 && input.getProcessors().get(0) == previous
            && input.getProcessors().get(1) == engine.getHudInputProcessor(), "previous, HUD, gesture");
        MageTouchInput gesture = (MageTouchInput) input.getProcessors().get(2);
        check(gesture.pollDirection() == 0 && gesture.pollAction(Long.MAX_VALUE, true) == 0,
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
        check(gesture.pollAction(Long.MAX_VALUE, true) == 0, "HUD tap never reaches mage");
        check(input.touchDown(480, 270, 0, Input.Buttons.LEFT), "gesture accepted");
        input.touchUp(480, 270, 0, Input.Buttons.LEFT);
        check(gesture.pollAction(Long.MAX_VALUE, true) == MageActions.SPELL
            && gesture.pollAction(Long.MAX_VALUE, true) == 0, "exactly one spell");
        input.touchDown(480, 270, 0, Input.Buttons.LEFT);
        input.touchUp(480, 270, 0, Input.Buttons.LEFT);
        setInputFocused(false);
        setInputFocused(true);
        check(gesture.pollAction(Long.MAX_VALUE, true) == 0, "focus loss clears a pending tap");
        scenes.frame(0, true); // Release after focus returns.
        MagePose pose = new MagePose(engine.api().entities().requireName("mage"), ForestBounds.fromGround(engine));
        pose.setPosition(180, pose.y());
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
        check(pose.x() == stoppedX && gesture.pollDirection() == 0, "pause cancels an active drag");
        input.touchUp(600, 270, 0, Input.Buttons.LEFT);
        check(gesture.pollAction(Long.MAX_VALUE, true) == 0, "late release after pause cannot cast");
        return gesture;
    }

    private void roundTrip(int index) {
        checkCounters();
        EntityRef mage = engine.api().entities().requireName("mage");
        OrthographicCamera camera = engine.getCamera();
        GoldLootSystem loot = engine.system(GoldLootSystem.class);
        loot.drop(100, 100);
        GoldLootController pile = loot.piles.first();
        MageTouchInput departing = checkGesture();
        departing.touchDown(480, 270, 0, Input.Buttons.LEFT);
        departing.touchUp(480, 270, 0, Input.Buttons.LEFT);
        InputProcessor expected = index == 4 ? new InputAdapter() : previous;
        if (expected != previous) Gdx.input.setInputProcessor(expected);

        check(scenes.request(new GameScene() {
            @Override public String name() { return ForestScene.NAME; }
            @Override public void beforeLoad() {
                check(mage.exists() && pile.isComplete() && loot.piles.size == 0, "release before replacement");
                check(Gdx.input.getInputProcessor() == expected, "restore only our own input binding");
                check(departing.pollAction(Long.MAX_VALUE, true) == 0, "exit drops an unconsumed tap");
            }
            @Override public void enter(SceneDirector director) {
                check(!mage.exists() && engine.getCamera() != camera, "old actor and camera retired");
                check(engine.system(GoldLootSystem.class) == null, "forest hook removed");
            }
        }), "request test destination");
        finishLoad();
        Gdx.input.setInputProcessor(previous);
        requestForest();
        finishLoad();
        check(!mage.exists() && engine.api().entities().requireName("mage").exists(), "fresh actor binding");
        check(loot != engine.system(GoldLootSystem.class), "fresh loot system");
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

    private void checkFailureAndRetry() {
        IllegalStateException expected = new IllegalStateException("Intentional World configuration failure");
        check(scenes.request(new GameScene() {
            @Override public String name() { return ForestScene.NAME; }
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
}
