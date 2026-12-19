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
import games.pixscape.runtime.component.ParticleEmitterComponent;
import games.pixscape.runtime.component.VisibilityComponent;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.loading.SceneLoadHandle;
import games.pixscape.runtime.render.VfxRenderState;

/** Real Murmures scene, reproducible camera paths and transition times. */
public final class ElfAppearanceSmokeTest extends ApplicationAdapter {
    private OrthographicCamera camera;
    private final Vector2 trunk = new Vector2(), view = new Vector2();
    private PixscapeEngine engine;
    private MageController mage;
    private ForestCamera follow;
    private ElfAppearanceController elves;
    private GoldLootSystem loot;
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
        engine.setPreRenderSystemCustomizer(builder -> builder.with(new GoldLootSystem(engine)));
        engine.loadProject(Gdx.files.internal("."));
        newGame();
    }

    private void newGame() {
        if (mage != null) mage.dispose();
        SceneLoadHandle load = engine.beginLoadScene(EnchantedForestGame.SCENE);
        while (!load.isReady() && !load.isFailed()) load.update();
        if (load.isFailed()) throw new IllegalStateException("Murmures", load.failure());
        mage = new MageController(engine);
        follow = new ForestCamera(engine, camera, mage.transform());
        EntityRef oak = engine.api().entities().requireName("vieux_chene");
        trunk.set(oak.transform().x(), oak.transform().y())
            .add(oak.spatial().footprintOffsetX(), oak.spatial().footprintOffsetY());
        radius = oak.spatial().footprintRadius();
        duo = engine.api().entities().requireName("elfes");
        smoke = engine.api().entities().requireName("fumee_elfes_duo");
        emitter = engine.getWorld().getMapper(ParticleEmitterComponent.class).get(smoke.entityId());
        loot = engine.getWorld().getSystem(GoldLootSystem.class);
        loot.bind(mage);
        hud = new GameHud(engine, mage);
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
            check(loot.elfGiftGiven() && mage.score() == 0 && mage.diamonds() <= 20, "repeated approaches cannot farm loot");
            gift();
            System.out.println("ElfAppearanceSmokeTest: " + checks + " checks, trunk=" + trunk
                + ", radius=" + radius + ", placed emitter restarts=" + restarts);
        } finally { Gdx.app.exit(); }
    }

    private void timings() {
        place(radius + 271, 0);
        step(.9f);
        check(restarts == 0, "outside entry radius");
        place(radius + 269, 0);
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
        place(radius + 399, 0);
        step(.6f);
        check(visible(duo) && restarts == 1, "hysteresis band");
        place(radius + 401, 0);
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
        place(150, 100);
        for (int i = 0; i < 50; i++) {
            mage.transform().moveBy(-8, 0);
            step(1f / 60);
            if (i == 25) check(restarts == before + 1 && visible(duo), "forecast exit before clipping");
        }
        check(!visible(duo) && restarts == before + 1, "moving west hides while near the trunk");
        step(1);
        check(restarts == before + 1, "no re-entry in the framing hysteresis band");
        place(-50, 100);
        mage.transform().moveBy(-8, 0); step(1f / 60);
        check(restarts == before + 1, "forecast vetoes an otherwise valid entry");
        step(.3f);
        mage.transform().moveBy(-8, 0); step(1f / 60);
        check(!visible(duo) && restarts == before + 2, "resume moving outward before reveal");
        place(-250, 100);
        for (int i = 0; i < 55; i++) {
            mage.transform().moveBy(8, 0);
            step(1f / 60);
        }
        check(visible(duo) && restarts == before + 3, "return to safe view without leaving approach radius");
    }

    private void sizesAndBounds() {
        int before = restarts;
        resizeView(540, 960);
        step(.51f);
        check(!visible(duo), "narrow viewport hides the pair");
        place(0, 0); step(1);
        check(restarts == before + 1, "near but insufficient width");
        place(350, 50); step(.25f);
        resizeView(180, 640); step(.4f);
        check(!visible(duo), "impossible framing cancels pending reveal");
        resizeView(540, 960); step(.6f);
        check(visible(duo), "portrait approach from east fits both elves");
        resizeView(1920, 600); step(1);
        check(visible(duo), "ultrawide view retains both elves");
        for (int sx : new int[]{-1, 1}) for (int sy : new int[]{-1, 1}) {
            mage.transform().setPosition(sx * 20000, sy * 20000);
            step(.6f);
            check(!visible(duo) && follow.bounds.contains(camera.position.x, camera.position.y), "map corner");
        }
        check(restarts == before + 4, "no repeated smoke at map edges");
    }

    private void walkPastOak() {
        resizeView(1280, 720);
        place(1110, 80);
        int before = restarts;
        for (int direction : new int[]{MageLocomotion.LEFT, MageLocomotion.RIGHT}) {
            for (int i = 0; i < 60; i++) {
                mage.update(1f / 30, direction);
                step(1f / 30);
            }
            check(visible(duo) == (direction == MageLocomotion.LEFT), "walking approach and retreat");
        }
        check(restarts == before + 2, "one puff per crossing on foot");
    }

    private void verticalPasses() {
        float branch = duo.transform().x() - trunk.x;
        crossVertically(0, MageLocomotion.DOWN);
        crossVertically(0, MageLocomotion.UP);
        for (int[] size : new int[][]{{1280, 720}, {540, 960}, {1920, 600}}) {
            resizeView(size[0], size[1]);
            crossVertically(branch, MageLocomotion.DOWN);
            crossVertically(branch, MageLocomotion.UP);
        }
    }

    private void crossVertically(float dx, int direction) {
        boolean down = direction == MageLocomotion.DOWN;
        mage.update(0, 0);
        place(dx, down ? 940 : -340);
        int before = restarts, reveals = 0, hides = 0;
        boolean danced = false;
        for (int i = 0; i < 80; i++) {
            boolean shown = visible(duo);
            mage.update(1f / 30, direction);
            step(1f / 30);
            if (!shown && visible(duo)) reveals++;
            if (shown && !visible(duo)) hides++;
            if (visible(duo) && duo.animation().frame() > 0 && !danced) {
                danced = true;
                if (dx != 0 && camera.viewportWidth == 1280) capture(down ? "down" : "up");
            }
        }
        String path = (down ? "down" : "up") + " at offset " + dx + " in "
            + camera.viewportWidth + "x" + camera.viewportHeight;
        check(reveals == 1 && hides == 1 && danced && restarts == before + 2,
            "expected one reveal, dance and hide moving " + path);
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
        check(!loot.elfGiftGiven() && loot.piles.size == 0, "cancelling before the dance preserves the gift");
        place(160, 0);
        for (int i = 0; i < 47; i++) step(1f / 60);
        check(!loot.elfGiftGiven() && visible(duo), "no diamonds during opening pose");
        step(.055f);
        check(loot.elfGiftGiven() && loot.piles.size == 1, "one gift on dance cue");
        GoldLootController pile = loot.piles.first();
        check(pile.kind == LootKind.DIAMOND && !pile.isCollectionRequested(), "only diamonds, no gold pile");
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
        float dx = pile.worldX - trunk.x, dy = pile.worldY - trunk.y;
        check(dx > radius + pile.radiusX + mage.transform().footRadius && dy < 0
            && follow.bounds.contains(pile.worldX, pile.worldY), "clear branch-side landing");
        // Leave without touching the landing area. A crossing would reserve the gift.
        step(.07f);
        place(1100, 0); step(.51f);
        check(!visible(duo) && pile.getState() == GoldLootController.State.APPEARING
            && count(air) > 0 && count(ground) > 0 && count(ground) + count(air) == 20,
            "each diamond switches layers individually after elves leave");
        step(.45f);
        check(count(air) == 0 && count(ground) == 20 && pile.getState() == GoldLootController.State.WAITING
            && !pile.isCollectionRequested(), "the untouched gift waits for the mage to return");
        Vector2 landed = diamond(ground, 0);
        for (int i = 0; i < 20; i++) {
            Vector2 point = diamond(ground, i);
            check(Math.abs(point.x - pile.worldX) <= pile.radiusX && Math.abs(point.y - pile.worldY) <= pile.radiusY,
                "all diamonds land in the same emitter footprint");
        }
        elves = new ElfAppearanceController(engine, mage, loot);
        place(160, 0); step(1); step(2);
        for (int i = 0; i < 4; i++) step(3); // Cross several full dance cycles.
        checkCounters(0);
        check(loot.piles.size == 1 && loot.piles.first() == pile
            && diamond(ground, 0).epsilonEquals(landed, .01f), "same pile through camera motion, dance changes and controller reset");
        capture("gift-pile");
        place(dx, dy);
        collectGift(pile);
        place(1100, 0); step(1);
        place(160, 0); step(2);
        check(loot.piles.size == 0 && loot.elfGiftGiven(), "no second gift after collection");
        checkCounters(20);

        newGame();
        checkCounters(0);
        place(dx + .4f * MageController.MOVE_SPEED, dy);
        for (int i = 0; i < 24; i++) {
            mage.update(1f / 60, MageLocomotion.LEFT);
            step(1f / 60);
        }
        mage.update(.01f, 0);
        step(.81f);
        check(loot.piles.size == 1 && loot.piles.first().isCollectionRequested(), "new game rearms the gift and reserves it on contact");
        checkCounters(0);
        pile = loot.piles.first();
        check(Vector2.dst(mage.transform().groundX(), mage.transform().groundY(), pile.worldX, pile.worldY) < 1,
            "mage can walk onto the drop site");
        Vector2 firstDiamond = null;
        for (int i = 0; i < 150 && pile.getState() == GoldLootController.State.APPEARING; i++) {
            step(.01f);
            int onGround = count(ground);
            if (onGround == 0) firstDiamond = diamond(air, 0);
            else if (firstDiamond != null) {
                check(firstDiamond.dst(diamond(ground, 0)) < 20, "no jump on the first layer switch");
                firstDiamond = null;
            }
        }
        step(.24f);
        check(pile.getState() == GoldLootController.State.WAITING && count(ground) == 20,
            "mage already waiting sees the whole pile before pickup");
        for (int i = 0; i < 12 && pile.getState() == GoldLootController.State.WAITING; i++) step(.001f);
        collectGift(pile);
        System.out.println("Gift target=" + pile.worldX + "," + pile.worldY + " delayed and immediate pickups passed");
    }

    private void collectGift(GoldLootController pile) {
        step(.001f);
        check(pile.getState() == GoldLootController.State.COLLECTING, "pickup starts after all diamonds settle");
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
        check(loot.piles.size == 0, "gift retired at last arrival");
    }

    private void checkCounters(int diamonds) {
        check(mage.score() == 0 && mage.diamonds() == diamonds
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
        follow.resize();
    }

    private void place(float dx, float dy) {
        MagePose pose = mage.transform();
        pose.moveBy(trunk.x + dx - pose.groundX(), trunk.y + dy - pose.groundY());
        step(0); // Sample the stationary fixture before measuring real motion.
    }

    private void step(float dt) {
        follow.follow();
        boolean wasVisible = visible(duo);
        float x = camera.position.x, y = camera.position.y, zoom = camera.zoom;
        elves.update(dt);
        loot.updateLoot(dt);
        hud.update();
        if (emitter.restartRequested) restarts++;
        check(camera.position.x == x && camera.position.y == y && camera.zoom == zoom, "camera unchanged");
        ScreenUtils.clear(0, 0, 0, 1);
        engine.update(dt);
        engine.render();
        if (!wasVisible && visible(duo)) {
            engine.api().layers().cameraCenter(duo.renderOrder().layerIndex(), view);
            check(Math.abs(view.x - duo.transform().x()) + 144 <= camera.viewportWidth * zoom * .44f
                && Math.abs(view.y - duo.transform().y()) + 76 <= camera.viewportHeight * zoom * .44f,
                "entire jump fits inside six percent margins");
        }
    }

    private boolean visible(EntityRef entity) {
        return engine.getWorld().getMapper(VisibilityComponent.class).get(entity.entityId()).visible;
    }

    private void capture(String name) {
        if (!Boolean.getBoolean("captureElves")) return;
        Pixmap p = Pixmap.createFromFrameBuffer(0, 0, 1280, 720);
        try { PixmapIO.writePNG(Gdx.files.local("../validation/local/elves-" + name + ".png"), p, 1, true); }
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
