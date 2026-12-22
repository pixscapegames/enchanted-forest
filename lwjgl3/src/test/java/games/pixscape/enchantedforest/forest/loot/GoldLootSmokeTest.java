package games.pixscape.enchantedforest.forest.loot;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ProgressBar;
import com.badlogic.gdx.scenes.scene2d.utils.SpriteDrawable;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.viewport.Viewport;
import games.pixscape.enchantedforest.ValidationFiles;
import games.pixscape.enchantedforest.forest.ForestTestSupport;
import games.pixscape.enchantedforest.forest.mage.MageController;
import games.pixscape.enchantedforest.forest.mage.MageTestDriver;
import games.pixscape.enchantedforest.forest.monsters.MonsterChecks;
import games.pixscape.enchantedforest.forest.terrain.ForestBounds;
import games.pixscape.enchantedforest.forest.view.GameHud;
import games.pixscape.enchantedforest.scene.GameProgress;
import games.pixscape.runtime.api.ActionsAPI;
import games.pixscape.runtime.api.Arc;
import games.pixscape.runtime.api.Motion;
import games.pixscape.runtime.api.CoordinatesAPI;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.api.Quad;
import games.pixscape.runtime.api.ScreenBatch;
import games.pixscape.runtime.component.LayerComponent;
import games.pixscape.runtime.component.LayerParallaxComponent;
import games.pixscape.runtime.component.VisibilityComponent;
import games.pixscape.runtime.component.spatial.SpatialFootprintComponent;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.hud.HudResources;
import games.pixscape.runtime.hud.HudScreenRuntime;
import games.pixscape.runtime.loading.SceneLoadHandle;
import games.pixscape.runtime.particle.ParticleEffect;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;

/** Real exported texture, native acquisition, world/HUD rendering and reward lifecycle. */
public final class GoldLootSmokeTest extends ApplicationAdapter {
    private final GameProgress progress = new GameProgress();
    private PixscapeEngine engine;
    private SceneLoadHandle loading;
    private OrthographicCamera camera;
    private MageController mage;
    private GameHud hud;
    private LootSystem loot;
    private int assertions;
    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration c = new Lwjgl3ApplicationConfiguration();
        c.setTitle("Enchanted Forest - gold loot check");
        c.setWindowedMode(1280, 720);
        c.setOpenGLEmulation(Lwjgl3ApplicationConfiguration.GLEmulation.GL30, 3, 2);
        new Lwjgl3Application(new GoldLootSmokeTest(), c);
    }
    @Override public void create() {
        camera = new OrthographicCamera(1280, 720); camera.update();
        engine = new PixscapeEngine().setWorldCamera(camera);
        LootSystem.configureWorld(engine);
        engine.loadProject(Gdx.files.internal("."));
        engine.resize(1280, 720);
        loading = engine.beginLoadScene(ForestTestSupport.sceneName());
    }
    @Override public void render() {
        loading.update();
        if (loading.isFailed()) { throw new IllegalStateException("Scene failed", loading.failure()); }
        if (!loading.isReady()) { return; }
        try {
            ForestBounds terrain = ForestBounds.fromGround(engine);
            mage = new MageController(engine, terrain);
            ForestTestSupport.follow(engine, terrain, mage.transform()).stopFollowing();
            hud = new GameHud(engine, mage, progress);
            loot = engine.system(LootSystem.class); loot.bind(mage, progress, hud);
            MonsterChecks.removePreviews(engine);
            step(0);
            checkTotals(0, 0);
            check("pieces_or_chute150.p".equals(LootKind.GOLD.effect)
                && "diamants_chute150.p".equals(LootKind.DIAMOND.effect), "Murmures gameplay effects");
            Vector2 start = ground();
            float x = start.x + 300, y = start.y;
            loot.dropGold(x, y);
            LootController pile = loot.piles.first();
            step(.3f); snapshot("gold-falling");
            check(progress.gold() == 0, "falling coins give no points");
            step(.56f); snapshot("gold-waiting");
            check(pile.getState() == LootController.State.WAITING, "settles into persistent pile");
            check(engine.getVfxState().activeCount == 20, "exactly twenty world coins, no duplicate Runtime emitter");
            check(engine.getVfxState().layerIndex[0] == mage.effects().groundLayer(), "world coins use ground effects");
            float coinX = engine.getVfxState().x1[0], coinY = engine.getVfxState().y1[0];
            step(100);
            check(engine.getVfxState().activeCount == 20 && engine.getVfxState().x1[0] == coinX
                && engine.getVfxState().y1[0] == coinY, "waiting never expires or drifts even beyond authored particle life");
            camera.position.x += 120; camera.update(); step(0);
            check(engine.getVfxState().x1[0] == coinX, "camera movement leaves the world pile fixed");
            verifyLayerPosition(coinX, coinY);
            checkViewports();
            moveGround(x, y); step(0);
            check(pile.getState() == LootController.State.WAITING, "paused contact cannot collect");
            step(.01f);
            check(pile.getState() == LootController.State.COLLECTING && progress.gold() == 0, "walking over pile launches collection without immediate credit");
            check(engine.getVfxState().activeCount == 0, "collection draws only in HUD, not twice");
            Vector2[] centers = new Vector2[LootController.ITEM_COUNT];
            Disposable probe = engine.api().render().afterHud(batch -> captureLoot(batch, centers));
            step(.35f); snapshot("gold-collecting");
            Vector2 waiting = centers[centers.length - 1], flying = centers[0];
            moveGround(x + 150, y + 100);
            camera.position.x += 150; camera.position.y += 100; camera.update(); step(0);
            snapshot("gold-collecting-camera-moved");
            Vector2 moved = centers[centers.length - 1];
            check(moved.epsilonEquals(waiting.x - 150 / camera.zoom, waiting.y - 100 / camera.zoom, .01f),
                "staggered coins stay at the drop site as the camera follows the mage");
            check(centers[0].x < flying.x && centers[0].x > flying.x - 150 / camera.zoom,
                "airborne coins blend the world origin with the fixed counter");
            engine.render();
            check(centers[centers.length - 1].epsilonEquals(moved, .01f), "reprojection never accumulates camera movement");
            probe.dispose();
            moveGround(x, y);
            check(progress.gold() == 0 && pile.getState() == LootController.State.COLLECTING,
                "rendering twice never advances flight or credits points");
            step(.30f);
            check(progress.gold() == 1, "first arrival awards one point");
            step(.025f);
            check(progress.gold() == 2, "next staggered arrival awards another point");
            int score = progress.gold(); step(0);
            check(progress.gold() == score, "pause freezes arrivals");
            // Resize the HUD viewport during flight; starts/dimensions adapt to the new HUD frame.
            engine.getActiveHud().root().getStage().getViewport().update(1024, 700, true);
            step(.2f); check(progress.gold() > score && progress.gold() < 20, "score grows during flight after resize");
            step(2);
            check(progress.gold() == 20 && loot.piles.size == 0, "exactly twenty points, cleanup after final arrival");
            check(engine.getActiveHud().label("label-1").getText().toString().equals("20"), "real label displays collected total");
            step(10); check(progress.gold() == 20, "completed collection cannot credit twice");
            loot.dropGold(x, y); loot.dropGold(x, y); step(.86f); step(2);
            check(progress.gold() == 60 && loot.piles.size == 0, "simultaneous early pickups award exactly forty more points");
            loot.dropGold(x, y);
            loot.update(.86f);
            loot.update(2);
            check(progress.gold() == 80 && loot.piles.size == 0, "all arrivals count even without rendering");
            step(0);
            checkTotals(80, 0);
            mixedLoot(x, y);
            moveGround(x, y);
            step(0);
            loot.dropGold(x, y);
            loot.update(.86f);
            loot.update(.7f);
            check(progress.gold() > 100 && progress.gold() < 120, "late first render preserves staggered flight time");
            step(0);
            loot.dropGold(x + 300, y); // Cancel a live application copy alongside the ongoing flight.
            ParticleEffect live = copyOf(loot.piles.peek());
            score = progress.gold();
            mage.dispose();
            engine.loadScene(ForestTestSupport.sceneName());
            loot.update(10);
            checkTotalsAfterClose(score, live);
            mage = null;
            System.out.println("GoldLootSmokeTest: " + assertions + " assertions passed");
        } finally { Gdx.app.exit(); }
    }
    private void mixedLoot(float x, float y) {
        Vector2 center = new Vector2(x + 300, y);
        loot.giveElfGift(center, new Vector2(x + 200, y + 400), new Vector2(x + 400, y + 400), .03f);
        loot.dropGold(center.x, center.y);
        LootController gems = loot.piles.first(), gold = loot.piles.peek();
        ParticleEffect blue = copyOf(gems), yellow = copyOf(gold);
        check(blue.getEmitters().first().getImagePaths().first().contains("diamant_bleu")
            && yellow.getEmitters().first().getImagePaths().first().contains("piece_or"),
            "native prepared copies use the exported diamond and gold images");
        step(.03f);
        moveGround(x + 600, y);
        step(.2f);
        check(gems.isCollectionRequested() && gold.isCollectionRequested()
            && gems.getState() == LootController.State.APPEARING, "one fast crossing reserves both falling piles");
        checkTotals(80, 0);
        HudScreenRuntime screens = (HudScreenRuntime) field(engine, "hudScreenRuntime");
        HudResources resources = (HudResources) field(screens.activeScreen(), "resources");
        Label firstGold = engine.getActiveHud().label("label-1");
        Label firstGems = engine.getActiveHud().label("label-2");
        screens.hide();
        CoordinatesAPI coordinates = engine.api().coordinates();
        Vector2 untouched = new Vector2(17, 29);
        check(!coordinates.hudAvailable() && !coordinates.worldToHud(mage.transform().layer(), x, y, untouched)
            && !coordinates.hudToWorld(mage.transform().layer(), x, y, untouched)
            && !coordinates.hudToScreen(x, y, untouched)
            && !coordinates.screenToHud(x, y, untouched) && untouched.x == 17 && untouched.y == 29,
            "missing HUD never supplies stale coordinates");
        ActionsAPI actions = engine.api().actions();
        Vector2 probePoint = new Vector2();
        EntityRef leader = engine.api().entities().requireName("mage");
        long transfer = actions.start(probePoint, actions.arcTo(leader, Motion.Space.HUD, Arc.fixed(0)).duration(.35f));
        step(2);
        check(hud.attachedCounter(LootKind.GOLD) == null && hud.attachedCounter(LootKind.DIAMOND) == null,
            "a hidden HUD has no live targets");
        check(gold.getState() == LootController.State.WAITING && gems.getState() == LootController.State.WAITING
            && progress.diamonds() == 0 && progress.gold() == 80, "both piles settle without a HUD");
        check(actions.isRunning(transfer) && probePoint.isZero(), "HUD transfer waits without consuming time");
        screens.showBorrowing("hud/game", resources);
        ProgressBar health = engine.getActiveHud().progressBar("progress-bar-1");
        ProgressBar.ProgressBarStyle style = new ProgressBar.ProgressBarStyle(health.getStyle());
        style.knobBefore = new TextureRegionDrawable(((SpriteDrawable) style.knobBefore).getSprite());
        health.setStyle(style);
        Label secondGold = engine.getActiveHud().label("label-1");
        Label secondGems = engine.getActiveHud().label("label-2");
        check(secondGold != firstGold && secondGems != firstGems, "new activation owns new labels");
        step(0);
        checkTotals(80, 0);
        check(health.getStyle() == style && style.knobBefore instanceof TextureRegionDrawable,
            "a valid non-sprite fill keeps its original style");
        Vector2 origin = leader.transform().origin(new Vector2());
        Vector2 projected = new Vector2();
        check(coordinates.worldToHud(mage.transform().layer(), origin.x, origin.y, projected),
            "published mage origin projects into the restored HUD");
        step(.35f);
        check(!actions.isRunning(transfer) && probePoint.equals(projected), "transfer resumes in stage units");
        Viewport viewport = engine.getActiveHud().root().getStage().getViewport();
        int width = viewport.getScreenWidth();
        viewport.setScreenWidth(0);
        check(!coordinates.hudAvailable() && !coordinates.worldToHud(mage.transform().layer(), x, y, untouched)
            && !coordinates.screenToHud(x, y, untouched)
            && untouched.x == 17 && untouched.y == 29, "collapsed HUD preserves output");
        loot.update(2);
        checkTotals(80, 0);
        viewport.setScreenWidth(width);
        check(coordinates.hudAvailable(), "same stage recovers after resize");
        snapshot("mixed-loot");
        check(released(blue) && released(yellow), "both native copies returned at HUD handoff");
        camera.position.x += 120;
        camera.update();
        engine.resize(1024, 700);
        Vector2[] centers = new Vector2[40];
        Disposable probe = engine.api().render().afterHud(batch -> captureLoot(batch, centers));
        step(.295f);
        engine.render();
        step(0);
        probe.dispose();
        checkTotals(80, 0);
        check(centers[0].dst(counterCenter("label-2")) < 25 && centers[20].dst(counterCenter("label-1")) < 25,
            "simultaneous flights approach their own counters after resize and camera movement");
        step(.006f);
        checkTotals(81, 1);
        check("80".contentEquals(firstGold.getText()) && "0".contentEquals(firstGems.getText()),
            "retired actors no longer receive balance changes");
        engine.getActiveHud().label("label-2").remove();
        step(1);
        check(progress.gold() == 100 && progress.diamonds() == 1 && loot.piles.size == 1 && loot.piles.first() == gems,
            "missing diamond destination cannot block gold or redirect diamonds");
        screens.showBorrowing("hud/game", resources);
        // Replace between simulation and drawing. The next frame has not called GameHud.update yet.
        engine.render();
        check(hud.attachedCounter(LootKind.DIAMOND) == engine.getActiveHud().label("label-2"),
            "drawing follows the new destination");
        checkTotals(100, 1);
        step(0);
        step(1);
        engine.render();
        step(2);
        checkTotals(100, 20);
        check("1".contentEquals(secondGems.getText()), "replacement leaves the previous counter untouched");
        check(loot.piles.size == 0, "HUD replacement resumes only outstanding arrivals");
    }

    private Vector2 counterCenter(String id) {
        Label label = engine.getActiveHud().label(id);
        Vector2 center = label.localToStageCoordinates(new Vector2(label.getWidth() / 2, label.getHeight() / 2));
        return label.getStage().getViewport().project(center);
    }

    private void checkTotals(int gold, int diamonds) {
        check(progress.gold() == gold && progress.diamonds() == diamonds
            && engine.getActiveHud().label("label-1").getText().toString().equals(String.valueOf(gold))
            && engine.getActiveHud().label("label-2").getText().toString().equals(String.valueOf(diamonds))
            && engine.getActiveHud().progressBar("progress-bar-1").getValue() == 100,
            "independent HUD totals " + gold + "/" + diamonds + " and unchanged health");
    }

    private void checkTotalsAfterClose(int score, ParticleEffect live) {
        check(progress.gold() == score && progress.diamonds() == 20 && loot.piles.size == 0 && released(live),
            "scene teardown releases remaining copies and cancels pending rewards");
    }

    // Test-only probes for HUD activation and native copy ownership, neither exposed by the gameplay API.
    private static Object field(Object owner, String name) {
        try {
            Field f = owner.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(owner);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private static ParticleEffect copyOf(LootController pile) {
        return (ParticleEffect) field(pile, "effect");
    }

    private static boolean released(ParticleEffect copy) {
        return (Integer) field(copy, "index") < 0;
    }

    // Sample the submitted quads during the active projection callback without drawing twice.
    private void captureLoot(ScreenBatch batch, Vector2[] centers) {
        int[] index = {0};
        ScreenBatch capture = (ScreenBatch) Proxy.newProxyInstance(ScreenBatch.class.getClassLoader(),
            new Class<?>[]{ScreenBatch.class}, (proxy, method, args) -> {
                if (method.getName().equals("height")) return batch.height();
                if (method.getName().equals("draw")) {
                    Quad q = (Quad) args[1];
                    centers[index[0]++] = new Vector2((q.getMinX() + q.getMaxX()) / 2, (q.getMinY() + q.getMaxY()) / 2);
                }
                return null;
            });
        loot.drawHud(capture);
        check(index[0] == centers.length, "each item submitted exactly once");
    }

    private void verifyLayerPosition(float coinX, float coinY) {
        // Modify only this test World. Keep the ground factors through the HUD handoff.
        int actor = engine.api().entities().requireName("mage").renderOrder().layerIndex();
        int ground = mage.effects().groundLayer();
        int actorId = layerEntity(actor), groundId = layerEntity(ground);
        LayerParallaxComponent factors = engine.getWorld().getMapper(LayerParallaxComponent.class).create(groundId);
        factors.factorX = .75f;
        factors.factorY = 1.25f;
        VisibilityComponent source = engine.getWorld().getMapper(VisibilityComponent.class).create(actorId);
        VisibilityComponent target = engine.getWorld().getMapper(VisibilityComponent.class).create(groundId);
        source.visible = false;
        Vector2 delta = engine.api().layers().offsetBetween(actor, ground, new Vector2());
        check(!delta.isZero(), "nontrivial ground offset");
        for (int i = 0; i < 2; i++) {
            step(0);
            check(engine.getVfxState().activeCount == 20
                && Math.abs(engine.getVfxState().x1[0] - coinX - delta.x) < .001f
                && Math.abs(engine.getVfxState().y1[0] - coinY - delta.y) < .001f,
                "hidden source still positions the pile exactly once");
        }
        source.visible = true;
        target.visible = false;
        step(0);
        check(engine.getVfxState().activeCount == 0, "hidden ground skips coin submission");
        target.visible = true;
    }

    private void checkViewports() {
        CoordinatesAPI coordinates = engine.api().coordinates();
        int layer = mage.effects().groundLayer();
        int bw = Gdx.graphics.getBackBufferWidth(), bh = Gdx.graphics.getBackBufferHeight();
        int sw = Gdx.graphics.getWidth(), sh = Gdx.graphics.getHeight();
        Viewport hud = engine.getActiveHud().root().getStage().getViewport();
        int hx = hud.getScreenX(), hy = hud.getScreenY(), hw = hud.getScreenWidth(), hh = hud.getScreenHeight();
        float oldX = camera.position.x, oldY = camera.position.y, zoom = camera.zoom;
        Vector2 point = new Vector2();
        try {
            hud.setScreenBounds(35, 29, sw - 80, sh - 60);
            camera.zoom = .75f;
            for (int w : new int[]{bw - 160, bw / 3}) {
                int h = bh - 110;
                Gdx.gl.glViewport(70, 50, w, h);
                camera.position.add(32, -16, 0);
                camera.update();
                // Fractions of the visible window, including a point outside the left bar.
                for (float u : new float[]{-.25f, 0, .5f, 1}) {
                    float v = 1 - u;
                    float x = camera.position.x * .75f + (u - .5f) * camera.viewportWidth * camera.zoom;
                    float y = camera.position.y * 1.25f + (v - .5f) * camera.viewportHeight * camera.zoom;
                    float sx = (70 + u * w) * sw / bw, sy = (50 + v * h) * sh / bh;
                    // Independent linear maps. .005 px covers float rounding near 5,000 world units.
                    check(coordinates.worldToScreen(layer, x, y, point) && point.epsilonEquals(sx, sy, .005f),
                        "logical screen edge " + u + " got " + point);
                    check(coordinates.screenToWorld(layer, sx, sy, point) && point.epsilonEquals(x, y, .005f),
                        "known world point");
                    float stageX = (sx - 35) * hud.getWorldWidth() / (sw - 80);
                    float stageY = (sy - 29) * hud.getWorldHeight() / (sh - 60);
                    check(coordinates.worldToHud(layer, x, y, point) && point.epsilonEquals(stageX, stageY, .005f),
                        "offset HUD point " + point + " expected " + stageX + "," + stageY);
                    check(coordinates.hudToWorld(layer, point.x, point.y, point) && point.epsilonEquals(x, y, .005f),
                        "stage to world round trip");
                    check(coordinates.hudToScreen(stageX, stageY, point) && point.epsilonEquals(sx, sy, .005f),
                        "stage to logical screen");
                    check(coordinates.screenToHud(point.x, point.y, point)
                            && point.epsilonEquals(stageX, stageY, .005f), "screen to HUD including viewport bars");
                }
            }
        } finally {
            hud.setScreenBounds(hx, hy, hw, hh);
            Gdx.gl.glViewport(0, 0, bw, bh);
            camera.position.set(oldX, oldY, camera.position.z);
            camera.zoom = zoom;
            camera.update();
        }
    }

    private int layerEntity(int index) {
        com.artemis.World world = engine.getWorld();
        com.artemis.utils.IntBag ids = world.getAspectSubscriptionManager()
            .get(com.artemis.Aspect.all(LayerComponent.class)).getEntities();
        for (int i = 0; i < ids.size(); i++) {
            if (world.getMapper(LayerComponent.class).get(ids.get(i)).layerIndex == index) {
                return ids.get(i);
            }
        }
        throw new AssertionError("Fixture missing layer " + index);
    }

    private Vector2 ground() {
        EntityRef actor = engine.api().entities().requireName("mage");
        SpatialFootprintComponent f = engine.getWorld().getMapper(SpatialFootprintComponent.class).get(actor.entityId());
        return new Vector2(mage.transform().x() + f.localOffsetXPx, mage.transform().y() + f.localOffsetYPx);
    }
    private void moveGround(float x, float y) {
        Vector2 p = ground(); MageTestDriver.placeAt(mage.transform(), mage.transform().x() + x - p.x, mage.transform().y() + y - p.y);
    }
    private void step(float dt) {
        loot.update(dt); hud.update();
        ScreenUtils.clear(.035f, .065f, .055f, 1);
        engine.update(dt); engine.render();
    }
    private void snapshot(String name) {
        Pixmap p = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        PixmapIO.writePNG(ValidationFiles.file(name + ".png"), p, -1, true); p.dispose();
    }
    private void check(boolean value, String message) { assertions++; if (!value) { throw new AssertionError(message); } }
    @Override public void dispose() {
        if (loot != null) { loot.cancel(); }
        if (mage != null) { mage.dispose(); }
        if (engine != null) { engine.dispose(); }
    }
}
