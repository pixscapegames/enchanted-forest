package games.pixscape.enchantedforest;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.ScreenUtils;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.api.Quad;
import games.pixscape.runtime.api.ScreenBatch;
import games.pixscape.runtime.component.LayerComponent;
import games.pixscape.runtime.component.LayerParallaxComponent;
import games.pixscape.runtime.component.VisibilityComponent;
import games.pixscape.runtime.component.spatial.SpatialFootprintComponent;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.loading.SceneLoadHandle;

import java.lang.reflect.Proxy;

/** Real exported texture, native acquisition, world/HUD rendering and reward lifecycle. */
public final class GoldLootSmokeTest extends ApplicationAdapter {
    private PixscapeEngine engine;
    private SceneLoadHandle loading;
    private OrthographicCamera camera;
    private MageController mage;
    private GameHud hud;
    private GoldLootSystem loot;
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
        engine.setPreRenderSystemCustomizer(builder -> builder.with(new GoldLootSystem(engine)));
        engine.loadProject(Gdx.files.internal("."));
        engine.resize(1280, 720);
        loading = engine.beginLoadScene(EnchantedForestGame.SCENE);
    }
    @Override public void render() {
        loading.update();
        if (loading.isFailed()) { throw new IllegalStateException("Scene failed", loading.failure()); }
        if (!loading.isReady()) { return; }
        try {
            mage = new MageController(engine);
            new ForestCamera(engine, camera, mage.transform()).follow();
            hud = new GameHud(engine, mage);
            loot = engine.getWorld().getSystem(GoldLootSystem.class); loot.bind(mage);
            MonsterController.removePreviews(engine);
            step(0);
            Vector2 start = ground();
            float x = start.x + 300, y = start.y;
            loot.drop(x, y);
            GoldLootController pile = loot.piles.first();
            step(.3f); snapshot("gold-falling");
            check(mage.score() == 0, "falling coins give no points");
            step(.56f); snapshot("gold-waiting");
            check(pile.getState() == GoldLootController.State.WAITING, "settles into persistent pile");
            check(engine.getVfxState().activeCount == 20, "exactly twenty world coins, no duplicate Runtime emitter");
            check(engine.getVfxState().layerIndex[0] == mage.effects().groundLayer(), "world coins use ground effects");
            float coinX = engine.getVfxState().x1[0], coinY = engine.getVfxState().y1[0];
            step(100);
            check(engine.getVfxState().activeCount == 20 && engine.getVfxState().x1[0] == coinX
                && engine.getVfxState().y1[0] == coinY, "waiting never expires or drifts even beyond authored particle life");
            camera.position.x += 120; camera.update(); step(0);
            check(engine.getVfxState().x1[0] == coinX, "camera movement leaves the world pile fixed");
            verifyLayerPosition(coinX, coinY);
            moveGround(x, y); step(0);
            check(pile.getState() == GoldLootController.State.WAITING, "paused contact cannot collect");
            step(.01f);
            check(pile.getState() == GoldLootController.State.COLLECTING && mage.score() == 0, "walking over pile launches collection without immediate credit");
            check(engine.getVfxState().activeCount == 0, "collection draws only in HUD, not twice");
            Vector2[] centers = new Vector2[GoldLootSystem.COINS];
            Disposable probe = engine.api().render().afterHud(batch -> captureCoins(pile, batch, centers));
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
            check(mage.score() == 0 && pile.getState() == GoldLootController.State.COLLECTING,
                "rendering twice never advances flight or credits points");
            step(.30f);
            check(mage.score() == 1, "first arrival awards one point");
            step(.025f);
            check(mage.score() == 2, "next staggered arrival awards another point");
            int score = mage.score(); step(0);
            check(mage.score() == score, "pause freezes arrivals");
            // Resize the HUD viewport during flight; starts/dimensions adapt to the new HUD frame.
            engine.getActiveHud().root().getStage().getViewport().update(1024, 700, true);
            step(.2f); check(mage.score() > score && mage.score() < 20, "score grows during flight after resize");
            step(2);
            check(mage.score() == 20 && loot.piles.size == 0, "exactly twenty points, cleanup after final arrival");
            check(engine.getActiveHud().label("label-1").getText().toString().equals("20"), "real label displays collected total");
            step(10); check(mage.score() == 20, "completed collection cannot credit twice");
            loot.drop(x, y); loot.drop(x, y); step(.86f); step(2);
            check(mage.score() == 60 && loot.piles.size == 0, "simultaneous early pickups award exactly forty more points");
            loot.drop(x, y);
            loot.updateLoot(.86f);
            loot.updateLoot(2);
            check(mage.score() == 80 && loot.piles.size == 0, "all arrivals count even without rendering");
            loot.drop(x, y);
            loot.updateLoot(.86f);
            loot.updateLoot(.7f);
            check(mage.score() > 80 && mage.score() < 100, "late first render preserves staggered flight time");
            step(0);
            loot.drop(x + 300, y); // Cancel a live application copy alongside the ongoing flight.
            score = mage.score(); loot.cancel(); step(10);
            check(mage.score() == score && loot.piles.size == 0, "teardown cancels pending rewards");
            System.out.println("GoldLootSmokeTest: " + assertions + " assertions passed");
        } finally { Gdx.app.exit(); }
    }
    // Sample the submitted quads during the active projection callback without drawing twice.
    private void captureCoins(GoldLootController pile, ScreenBatch batch, Vector2[] centers) {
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
        Label label = engine.getActiveHud().label("label-1");
        Vector2 target = label.localToStageCoordinates(new Vector2(label.getWidth() / 2, label.getHeight() / 2));
        int layer = engine.api().entities().requireName("mage").renderOrder().layerIndex();
        pile.drawHud(capture, layer, label.getStage().getViewport(), target);
        check(index[0] == centers.length, "each coin submitted exactly once");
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
        Vector2 p = ground(); mage.transform().setPosition(mage.transform().x() + x - p.x, mage.transform().y() + y - p.y);
    }
    private void step(float dt) {
        loot.updateLoot(dt); hud.update();
        ScreenUtils.clear(.035f, .065f, .055f, 1);
        engine.update(dt); engine.render();
    }
    private void snapshot(String name) {
        Pixmap p = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        PixmapIO.writePNG(Gdx.files.local("../validation/local/" + name + ".png"), p, -1, true); p.dispose();
    }
    private void check(boolean value, String message) { assertions++; if (!value) { throw new AssertionError(message); } }
    @Override public void dispose() {
        if (loot != null) { loot.cancel(); }
        if (mage != null) { mage.dispose(); }
        if (engine != null) { engine.dispose(); }
    }
}
