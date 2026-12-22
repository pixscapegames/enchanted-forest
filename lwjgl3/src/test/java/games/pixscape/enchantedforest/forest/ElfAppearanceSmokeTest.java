package games.pixscape.enchantedforest.forest;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.ScreenUtils;
import games.pixscape.enchantedforest.ValidationFiles;
import games.pixscape.enchantedforest.forest.loot.LootChecks;
import games.pixscape.enchantedforest.forest.loot.LootController;
import games.pixscape.enchantedforest.forest.loot.LootKind;
import games.pixscape.enchantedforest.forest.loot.LootSystem;
import games.pixscape.enchantedforest.forest.mage.MageController;
import games.pixscape.enchantedforest.forest.mage.MagePose;
import games.pixscape.enchantedforest.forest.mage.MageTestDriver;
import games.pixscape.enchantedforest.forest.terrain.ForestBounds;
import games.pixscape.runtime.api.CameraAPI;
import games.pixscape.enchantedforest.forest.view.GameHud;
import games.pixscape.enchantedforest.scene.GameProgress;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.component.ParticleEmitterComponent;
import games.pixscape.runtime.component.VisibilityComponent;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.loading.SceneLoadHandle;
import games.pixscape.runtime.render.VfxRenderState;

/** Real Murmures scene, reproducible camera paths and transition times. */
public final class ElfAppearanceSmokeTest extends ApplicationAdapter {
    private OrthographicCamera camera;
    private final Vector2 trunk = new Vector2();
    private GameProgress progress;
    private ForestBounds terrain;
    private PixscapeEngine engine;
    private MageController mage;
    private CameraAPI follow;
    private ElfAppearanceController elves;
    private LootSystem loot;
    private GameHud hud;
    private EntityRef duo, smoke;
    private ParticleEmitterComponent emitter;
    private float radius;
    private int restarts, checks;

    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setInitialVisible(false);
        config.setWindowedMode(1280, 720);
        config.setOpenGLEmulation(Lwjgl3ApplicationConfiguration.GLEmulation.GL30, 3, 2);
        new Lwjgl3Application(new ElfAppearanceSmokeTest(), config);
    }

    @Override public void create() {
        camera = new OrthographicCamera(1280, 720);
        engine = new PixscapeEngine().setWorldCamera(camera);
        LootSystem.configureWorld(engine);
        engine.loadProject(Gdx.files.internal("."));
        newGame();
    }

    private void newGame() {
        if (mage != null) mage.dispose();
        SceneLoadHandle load = engine.beginLoadScene(ForestScene.NAME);
        while (!load.isReady() && !load.isFailed()) load.update();
        if (load.isFailed()) throw new IllegalStateException("Murmures", load.failure());
        progress = new GameProgress();
        terrain = ForestBounds.fromGround(engine);
        mage = new MageController(engine, terrain);
        follow = ForestTestSupport.follow(engine, terrain, mage.transform());
        EntityRef oak = engine.api().entities().requireName("vieux_chene");
        trunk.set(oak.spatial().footprintOffsetX(), oak.spatial().footprintOffsetY())
            .rotateRad(oak.transform().rotationRad()).add(oak.transform().x(), oak.transform().y());
        radius = oak.spatial().footprintRadius();
        duo = engine.api().entities().requireName("elfes");
        smoke = engine.api().entities().requireName("fumee_elfes_duo");
        emitter = engine.getWorld().getMapper(ParticleEmitterComponent.class).get(smoke.entityId());
        loot = engine.system(LootSystem.class);
        hud = new GameHud(engine, mage, progress);
        loot.bind(mage, progress, hud);
        elves = new ElfAppearanceController(engine, mage, loot);
    }

    @Override public void render() {
        try {
            step(0);
            check(!visible(duo) && !duo.animation().isPlaying(), "hidden and paused at READY");
            check(visible(smoke) && smoke.particles().isPaused() && !smoke.particles().isLooping()
                && "fumee_elfes_duo.p".equals(emitter.effectPath), "placed one-shot emitter");
            check(smoke.renderOrder().layerIndex() == duo.renderOrder().layerIndex()
                && smoke.renderOrder().zIndex() > duo.renderOrder().zIndex(), "smoke in front of elves");
            timings();
            reversals();
            cameraPaths();
            sizesAndBounds();
            walkPastOak();
            verticalPasses();
            check(loot.elfGiftGiven() && progress.gold() == 0 && progress.diamonds() <= 20, "repeated approaches cannot farm loot");
            gift();
            System.out.println("ElfAppearanceSmokeTest: " + checks + " checks, trunk=" + trunk
                + ", radius=" + radius + ", placed emitter restarts=" + restarts);
        } finally { Gdx.app.exit(); }
    }

    private void timings() {
        place(radius + 271, 0);
        step(.9f);
        check(restarts == 0, "outside entry radius");
        place(radius + 270, 0);
        check(mage.transform().groundX() - trunk.x == radius + 270, "exact reference boundary");
        for (int i = 0; i < 29; i++) step(1f / 60);
        step(0);
        check(!visible(duo) && restarts == 1, "wind-up and pause");
        step(1f / 60);
        check(visible(duo) && !duo.animation().isPlaying() && duo.animation().frame() == 0,
            "reveal in opening pose at half a second");
        capture("reveal");
        step(.29f);
        check(!duo.animation().isPlaying(), "still in opening pose");
        step(.21f);
        check(duo.animation().frame() == 1, "only the remaining 0.20 seconds advance the dance");
        step(.1f);
        check(duo.animation().isPlaying(), "dance continues");
        float time = duo.animation().stateTime();
        step(0);
        check(duo.animation().stateTime() == time, "pause freezes dance");
        for (int i = 0; i < 60; i++) step(1f / 60);
        capture("dance");
        check(smoke.particles().prepareEffect().isComplete(), "puff dissipates without removing the emitter");
        place(0, -radius - 270);
        step(.6f);
        check(visible(duo) && restarts == 1, "south boundary belongs to the same circle");
        place(0, -radius - 271);
        for (int i = 0; i < 29; i++) step(1f / 60);
        check(visible(duo) && restarts == 2, "visible until exit cue");
        step(1f / 60);
        capture("hide");
        check(!visible(duo) && !duo.animation().isPlaying(), "hidden at exit cue");
    }

    private void reversals() {
        int before = restarts;
        place(250, 150); step(.35f);
        place(1000, 150); step(.3f); step(.8f);
        check(!visible(duo) && restarts == before + 1, "abort before reveal");
        place(250, 150); step(.56f);
        check(visible(duo) && duo.animation().frame() == 0, "new reveal starts from frame zero");
        place(1000, 150); step(.05f);
        place(250, 150); step(.05f);
        check(visible(duo) && !duo.animation().isPlaying(), "short reversal preserves the initial pose");
        place(1000, 150); step(.2f); step(.31f); step(.5f);
        check(!visible(duo) && !duo.animation().isPlaying(), "leave during pose cancels dance cue");
        place(250, 150); step(1.05f); step(.1f);
        place(1000, 150); step(.35f);
        place(250, 150); step(.3f); step(.8f);
        check(visible(duo) && duo.animation().isPlaying() && restarts == before + 6, "abort before hide");
    }

    private void cameraPaths() {
        int before = restarts;
        place(0, 0);
        camera.position.add(1200, -600, 0);
        camera.update();
        renderStep(.6f);
        check(visible(duo) && restarts == before, "camera motion alone cannot hide the pair");
        place(310, 310);
        step(.6f);
        check(!visible(duo) && restarts == before + 1, "outside the circle even within both axis limits");
        camera.position.add(-600, 300, 0);
        camera.update();
        renderStep(.6f);
        check(!visible(duo) && restarts == before + 1, "camera motion alone cannot start a reveal");

        place(0, 0);
        elves = new ElfAppearanceController(engine, mage, loot);
        step(.25f);
        step(0);
        step(.25f);
        check(visible(duo) && restarts == before + 2, "first placement at the center starts one entrance");
    }

    private void sizesAndBounds() {
        place(350, 0);
        int before = restarts;
        float x = mage.transform().groundX(), y = mage.transform().groundY();
        resizeView(540, 960);
        step(.51f);
        check(!visible(duo), "portrait width reduces the radius");
        resizeView(1920, 720);
        step(.51f);
        check(visible(duo), "landscape height restores the radius");
        camera.zoom *= .5f;
        step(.51f);
        check(!visible(duo), "zoom changes the visible world distance");
        resizeView(1280, 720);
        step(.51f);
        check(visible(duo) && restarts == before + 4, "one puff per resize or zoom crossing");
        check(mage.transform().groundX() == x && mage.transform().groundY() == y, "stationary mage");

        for (int sx : new int[]{-1, 1}) for (int sy : new int[]{-1, 1}) {
            MageTestDriver.placeAt(mage.transform(), sx * 20000, sy * 20000);
            step(.6f);
            check(!visible(duo) && terrain.contains(camera.position.x, camera.position.y), "map corner");
        }
        check(restarts == before + 5, "no repeated smoke at map edges");
    }

    private void walkPastOak() {
        resizeView(1280, 720);
        place(1110, 80);
        int before = restarts;
        for (int direction : new int[]{MageTestDriver.left(), MageTestDriver.right()}) {
            for (int i = 0; i < 60; i++) {
                MageTestDriver.stepMage(mage, 1f / 30, direction);
                step(1f / 30);
            }
            check(visible(duo) == (direction == MageTestDriver.left()), "walking approach and retreat");
        }
        check(restarts == before + 2, "one puff per crossing on foot");
    }

    private void verticalPasses() {
        float branch = duo.transform().x() - trunk.x;
        for (int[] size : new int[][]{{1280, 720}, {540, 960}, {1920, 600}}) {
            resizeView(size[0], size[1]);
            crossVertically(0, MageTestDriver.down());
            crossVertically(0, MageTestDriver.up());
            crossVertically(branch, MageTestDriver.down());
            crossVertically(branch, MageTestDriver.up());
        }
    }

    private void crossVertically(float dx, int direction) {
        boolean down = direction == MageTestDriver.down();
        MageTestDriver.stepMage(mage, 0, 0);
        place(dx, down ? 940 : -940);
        int before = restarts, reveals = 0, hides = 0;
        boolean danced = false;
        for (int i = 0; i < 120; i++) {
            boolean shown = visible(duo);
            MageTestDriver.stepMage(mage, 1f / 30, direction);
            step(1f / 30);
            if (!shown && visible(duo)) reveals++;
            if (shown && !visible(duo)) hides++;
            if (visible(duo) && duo.animation().frame() > 0 && !danced) {
                danced = true;
                if (dx == 0 && camera.viewportWidth == 1280) capture(down ? "down" : "up");
            }
        }
        String path = (down ? "down" : "up") + " at offset " + dx + " in "
            + camera.viewportWidth + "x" + camera.viewportHeight;
        if (dx == 0) {
            check(reveals == 1 && hides == 1 && danced && restarts == before + 2,
                "one reveal, dance and hide moving " + path);
        } else {
            check(reveals == 0 && hides == 0 && !danced && restarts == before,
                "the branch outside the circle does not extend its reach " + path);
        }
        System.out.println("Vertical crossing passed: " + path);
    }

    private void gift() {
        resizeView(1280, 720);
        newGame();
        checkCounters(0);
        place(160, 0); step(.35f);
        place(1100, 0); step(.6f);
        place(160, 0); step(.6f);
        place(1100, 0); step(.6f);
        check(!loot.elfGiftGiven() && LootChecks.piles(loot).size == 0, "cancelling before the dance preserves the gift");
        place(160, 0);
        for (int i = 0; i < 47; i++) step(1f / 60);
        check(!loot.elfGiftGiven() && visible(duo), "no diamonds during opening pose");
        step(.055f);
        check(loot.elfGiftGiven() && LootChecks.piles(loot).size == 1, "one gift on dance cue");
        LootController pile = LootChecks.piles(loot).first();
        check(LootChecks.kind(pile) == LootKind.DIAMOND && !LootChecks.requested(pile), "only diamonds, no gold pile");
        checkCounters(0);
        int air = engine.api().layers().requireIndex("air");
        int ground = engine.api().layers().requireIndex("ground effects");
        check(air > duo.renderOrder().layerIndex() && ground < duo.renderOrder().layerIndex(), "flight in front of branch");
        check(count(air) == 2, "stagger starts with only two diamonds on a partial first step");
        Vector2 left = diamond(air, 0), right = diamond(air, 1);
        check(left.x < duo.transform().x() && right.x > duo.transform().x(), "opposite hand origins");
        step(0);
        check(diamond(air, 0).epsilonEquals(left, .01f), "pause freezes toss");
        int launched = 2;
        for (int i = 1; i <= 41; i++) {
            step(.01f);
            int flying = count(air);
            while (launched < flying) {
                boolean fromLeft = diamond(air, launched).x < duo.transform().x();
                check(fromLeft == (launched % 2 == 0), "alternate hands for diamond " + launched);
                launched++;
            }
            if (i == 15) check(diamond(air, 0).y > left.y && diamond(air, 1).y > right.y, "both hands toss upward");
        }
        check(launched == 20 && count(ground) == 0 && diamond(air, 0).x < left.x - 40,
            "ten diamonds from each elf travel horizontally");
        capture("gift-flight");
        step(.20f);
        capture("gift-arc");
        float dx = LootChecks.x(pile) - trunk.x, dy = LootChecks.y(pile) - trunk.y;
        check(dx > radius + LootChecks.radiusX(pile) + mage.transform().footRadius() && dy < 0
            && terrain.contains(LootChecks.x(pile), LootChecks.y(pile)), "clear branch-side landing");
        // Leave without touching the landing area. A crossing would reserve the gift.
        step(.07f);
        place(1100, 0); step(.51f);
        check(!visible(duo) && pile.getState() == LootController.State.APPEARING
            && count(air) > 0 && count(ground) > 0 && count(ground) + count(air) == 20,
            "each diamond switches layers individually after elves leave");
        step(.45f);
        check(count(air) == 0 && count(ground) == 20 && pile.getState() == LootController.State.WAITING
            && !LootChecks.requested(pile), "the untouched gift waits for the mage to return");
        Vector2 landed = diamond(ground, 0);
        for (int i = 0; i < 20; i++) {
            Vector2 point = diamond(ground, i);
            check(Math.abs(point.x - LootChecks.x(pile)) <= LootChecks.radiusX(pile) && Math.abs(point.y - LootChecks.y(pile)) <= LootChecks.radiusY(pile),
                "all diamonds land in the same emitter footprint");
        }
        elves = new ElfAppearanceController(engine, mage, loot);
        place(160, 0); step(1); step(2);
        for (int i = 0; i < 4; i++) step(3); // Cross several full dance cycles.
        checkCounters(0);
        check(LootChecks.piles(loot).size == 1 && LootChecks.piles(loot).first() == pile
            && diamond(ground, 0).epsilonEquals(landed, .01f), "same pile through camera motion, dance changes and controller reset");
        capture("gift-pile");
        place(dx, dy);
        collectGift(pile);
        place(1100, 0); step(1);
        place(160, 0); step(2);
        check(LootChecks.piles(loot).size == 0 && loot.elfGiftGiven(), "no second gift after collection");
        checkCounters(20);

        newGame();
        checkCounters(0);
        place(dx + .4f * MageTestDriver.walkSpeed(), dy);
        for (int i = 0; i < 24; i++) {
            MageTestDriver.stepMage(mage, 1f / 60, MageTestDriver.left());
            step(1f / 60);
        }
        MageTestDriver.stepMage(mage, .01f, 0);
        step(.81f);
        check(LootChecks.piles(loot).size == 1 && LootChecks.requested(LootChecks.piles(loot).first()), "new game rearms the gift and reserves it on contact");
        checkCounters(0);
        pile = LootChecks.piles(loot).first();
        check(Vector2.dst(mage.transform().groundX(), mage.transform().groundY(), LootChecks.x(pile), LootChecks.y(pile)) < 1,
            "mage can walk onto the drop site");
        Vector2 firstDiamond = null;
        for (int i = 0; i < 150 && pile.getState() == LootController.State.APPEARING; i++) {
            step(.01f);
            int onGround = count(ground);
            if (onGround == 0) firstDiamond = diamond(air, 0);
            else if (firstDiamond != null) {
                check(firstDiamond.dst(diamond(ground, 0)) < 20, "no jump on the first layer switch");
                firstDiamond = null;
            }
        }
        step(.24f);
        check(pile.getState() == LootController.State.WAITING && count(ground) == 20,
            "mage already waiting sees the whole pile before pickup");
        for (int i = 0; i < 12 && pile.getState() == LootController.State.WAITING; i++) step(.001f);
        collectGift(pile);
        System.out.println("Gift target=" + LootChecks.x(pile) + "," + LootChecks.y(pile) + " delayed and immediate pickups passed");
    }

    private void collectGift(LootController pile) {
        step(.001f);
        check(pile.getState() == LootController.State.COLLECTING, "pickup starts after all diamonds settle");
        checkCounters(0);
        step(.35f);
        capture("diamonds-collecting");
        step(.297f);
        checkCounters(0);
        for (int i = 1; i <= 20; i++) {
            step(i == 1 ? .003f : .025f);
            checkCounters(i);
        }
        capture("diamonds-collected");
        check(LootChecks.piles(loot).size == 0, "gift retired at last arrival");
    }

    private void checkCounters(int diamonds) {
        check(progress.gold() == 0 && progress.diamonds() == diamonds
            && engine.getActiveHud().label("label-1").getText().toString().equals("0")
            && engine.getActiveHud().label("label-2").getText().toString().equals(Integer.toString(diamonds)),
            "expected zero gold and " + diamonds + " diamonds on the mage and HUD");
    }

    private int count(int layer) {
        VfxRenderState vfx = engine.getVfxState();
        int n = 0;
        for (int i = 0; i < vfx.activeCount; i++) if (vfx.layerIndex[i] == layer) n++;
        return n;
    }

    private Vector2 diamond(int layer, int index) {
        VfxRenderState vfx = engine.getVfxState();
        for (int i = 0; i < vfx.activeCount; i++) {
            if (vfx.layerIndex[i] == layer && index-- == 0)
                return new Vector2((vfx.x1[i] + vfx.x3[i]) * .5f, (vfx.y1[i] + vfx.y3[i]) * .5f);
        }
        throw new AssertionError("Missing diamond on layer " + layer);
    }

    private void resizeView(int w, int h) {
        engine.resize(w, h);
        follow.zoom(terrain.zoomFor(camera.viewportWidth, camera.viewportHeight));
    }

    private void place(float dx, float dy) {
        MagePose pose = mage.transform();
        MageTestDriver.moveBy(pose, trunk.x + dx - pose.groundX(), trunk.y + dy - pose.groundY());
        step(0); // Sample the stationary fixture before measuring real motion.
    }

    private void step(float dt) {
        follow.sync();
        renderStep(dt);
    }

    private void renderStep(float dt) {
        float x = camera.position.x, y = camera.position.y, zoom = camera.zoom;
        elves.update(dt);
        loot.update(dt);
        hud.update();
        if (emitter.restartRequested) restarts++;
        check(camera.position.x == x && camera.position.y == y && camera.zoom == zoom, "camera unchanged");
        ScreenUtils.clear(0, 0, 0, 1);
        engine.update(dt);
        engine.render();
    }

    private boolean visible(EntityRef entity) {
        return engine.getWorld().getMapper(VisibilityComponent.class).get(entity.entityId()).visible;
    }

    private void capture(String name) {
        if (!Boolean.getBoolean("captureElves")) return;
        Pixmap p = Pixmap.createFromFrameBuffer(0, 0, 1280, 720);
        try { PixmapIO.writePNG(ValidationFiles.file("elves-" + name + ".png"), p, 1, true); }
        finally { p.dispose(); }
    }

    private void check(boolean ok, String message) {
        checks++;
        if (!ok) throw new AssertionError(message + ", restarts=" + restarts);
    }

    @Override public void dispose() {
        if (mage != null) mage.dispose();
        if (engine != null) engine.dispose();
    }
}
