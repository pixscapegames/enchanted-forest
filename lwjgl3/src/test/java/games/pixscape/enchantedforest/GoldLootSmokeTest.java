package games.pixscape.enchantedforest;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.ScreenUtils;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.component.spatial.SpatialFootprintComponent;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.loading.SceneLoadHandle;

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
        loading = engine.beginLoadScene("main");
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
            moveGround(x, y); step(0);
            check(pile.getState() == GoldLootController.State.WAITING, "paused contact cannot collect");
            step(.01f);
            check(pile.getState() == GoldLootController.State.COLLECTING && mage.score() == 0, "walking over pile launches collection without immediate credit");
            check(engine.getVfxState().activeCount == 0, "collection draws only in HUD, not twice");
            step(.35f); snapshot("gold-collecting");
            camera.position.x += 150; camera.position.y += 100; camera.update(); step(0);
            snapshot("gold-collecting-camera-moved");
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
            check(engine.getActiveHud().label("label-1").getText().toString().equals("Points: 20"), "real label displays collected total");
            step(10); check(mage.score() == 20, "completed collection cannot credit twice");
            loot.drop(x, y); loot.drop(x, y); step(.86f); step(2);
            check(mage.score() == 60 && loot.piles.size == 0, "simultaneous early pickups award exactly forty more points");
            loot.drop(x, y); step(.86f); step(.7f);
            score = mage.score(); loot.cancel(); step(10);
            check(mage.score() == score && loot.piles.size == 0, "teardown cancels pending rewards");
            System.out.println("GoldLootSmokeTest: " + assertions + " assertions passed");
        } finally { Gdx.app.exit(); }
    }
    private Vector2 ground() {
        EntityRef actor = engine.api().entities().requireName("mage");
        SpatialFootprintComponent f = engine.getWorld().getMapper(SpatialFootprintComponent.class).get(actor.entityId());
        return new Vector2(actor.transform().x() + f.localOffsetXPx, actor.transform().y() + f.localOffsetYPx);
    }
    private void moveGround(float x, float y) {
        Vector2 p = ground(); mage.transform().setPosition(mage.transform().x() + x - p.x, mage.transform().y() + y - p.y);
    }
    private void step(float dt) {
        loot.updateLoot(dt); hud.update();
        ScreenUtils.clear(.035f, .065f, .055f, 1);
        engine.update(dt); engine.render(); loot.drawHud();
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
