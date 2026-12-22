package games.pixscape.enchantedforest.forest.mage;

import com.artemis.Aspect;
import com.artemis.utils.IntBag;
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
import games.pixscape.enchantedforest.forest.ForestTestSupport;
import games.pixscape.enchantedforest.forest.terrain.ForestBounds;
import games.pixscape.runtime.api.CameraAPI;
import games.pixscape.enchantedforest.forest.view.GameHud;
import games.pixscape.enchantedforest.scene.GameProgress;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.component.ParticleEmitterComponent;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.loading.SceneLoadHandle;
import games.pixscape.runtime.particle.ParticleEmitter;
import games.pixscape.runtime.render.VfxRenderState;

import static games.pixscape.enchantedforest.forest.mage.MageActions.*;
import static games.pixscape.enchantedforest.forest.mage.MageLocomotion.*;

/** Real Murmures export, GL30, simulated time. Add -PcaptureTrail for 1280x720 frames at 30 fps. */
public final class MageTrailSmokeTest extends ApplicationAdapter {
    private static final float DT = 1f / 60;
    private OrthographicCamera camera;
    private final GameProgress progress = new GameProgress();
    private ForestBounds terrain;
    private PixscapeEngine engine;
    private MageController mage;
    private CameraAPI follow;
    private int assertions;

    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("Enchanted Forest - mage trail");
        config.setWindowedMode(1280, 720);
        config.setOpenGLEmulation(Lwjgl3ApplicationConfiguration.GLEmulation.GL30, 3, 2);
        new Lwjgl3Application(new MageTrailSmokeTest(), config);
    }

    @Override public void create() {
        camera = new OrthographicCamera(1280, 720);
        engine = new PixscapeEngine().setWorldCamera(camera);
        engine.loadProject(Gdx.files.internal("."));
        engine.resize(1280, 720);
    }

    private void load() {
        SceneLoadHandle loading = engine.beginLoadScene(ForestTestSupport.sceneName());
        while (!loading.isReady() && !loading.isFailed()) loading.update();
        if (loading.isFailed()) throw new IllegalStateException("Scene failed", loading.failure());
        terrain = ForestBounds.fromGround(engine);
        mage = new MageController(engine, terrain);
        follow = ForestTestSupport.follow(engine, terrain, mage.transform());
        new GameHud(engine, mage, progress);
        step(0, 0, DT);
        check(count(false) == 0, "no trail at rest");
        for (String name : new String[]{"mage_trail_mist", "mage_trail_dust", "mage_trail_spark"})
            check(engine.getAtlasRuntimeService().resolveBindingByName(name, engine.getCurrentSceneAtlasTag()) != null,
                "missing atlas region " + name);
    }

    @Override public void render() {
        try {
            load();
            if (Boolean.getBoolean("captureTrail")) capture();
            directions();
            limits();
            interruptions();
            EntityRef old = walk();
            MageController retired = mage;
            load();
            retired.dispose();
            check(!old.exists(), "reload invalidates the old trail");
            EntityRef current = walk();
            mage.actor().remove();
            engine.update(0);
            engine.render();
            mage.update(DT, 0);
            engine.update(DT);
            engine.render();
            check(!current.exists() && count(false) == 0, "mage deletion removes the active source");
            System.out.println("MageTrailSmokeTest: " + assertions + " assertions passed");
        } finally {
            Gdx.app.exit();
        }
    }

    private void directions() {
        EntityRef source = walk();
        check(source.particles().isIgnoringAmbientLighting(), "trail ignores ambient lighting");
        check(source.renderOrder().layerIndex() == mage.effects().groundLayer()
            && mage.effects().groundLayer() < mage.actor().renderOrder().layerIndex(), "trail under mage");
        check(source.particles().prepareEffect().getEmitters().size == 3, "three emitters");
        for (ParticleEmitter emitter : source.particles().prepareEffect().getEmitters())
            check(emitter.isContinuous() && !emitter.isAttached() && emitter.isAdditive(), "authored emission");
        float start = camera.position.x;
        frames(RIGHT, 24);
        VfxRenderState vfx = engine.getVfxState();
        boolean behind = false;
        for (int i = 0; i < vfx.activeCount; i++) {
            if (vfx.sourceEmitter[i] != source.entityId()) continue;
            check(vfx.ignoreAmbientLighting[i], "ambient exemption reaches the rendered trail");
            float cx = (vfx.x1[i] + vfx.x2[i] + vfx.x3[i] + vfx.x4[i]) * .25f;
            if (cx < start + 60) behind = true;
        }
        check(camera.position.x > start + 120 && behind, "older particles remain on the path through camera travel");
        checkDarkness(source);
        for (int keys : new int[]{LEFT, RIGHT, UP, DOWN, LEFT | DOWN, RIGHT | DOWN, RIGHT | UP, LEFT | UP}) {
            frames(keys, 36);
            check(source.exists() && source.particles().isLooping() && count(false) == 1, "same source through turns");
            anchor(source, ((keys & RIGHT) != 0 ? 1 : 0) - ((keys & LEFT) != 0 ? 1 : 0),
                ((keys & UP) != 0 ? 1 : 0) - ((keys & DOWN) != 0 ? 1 : 0));
        }
        int live = particles(source);
        step(0, 0, DT);
        check(!source.particles().isLooping() && particles(source) > 0 && particles(source) <= live, "normal stop drains");
        float stopX = source.transform().x();
        EntityRef next = walk();
        check(source.exists() && source.entityId() != next.entityId() && count(false) == 2, "independent restart");
        frames(RIGHT, 6);
        check(source.exists() && source.transform().x() == stopX, "old emitter stays put");
        frames(RIGHT, 46);
        step(RIGHT, 0, DT);
        check(!source.exists() && next.exists() && count(false) == 1, "tail retires within 900 ms plus one step");
        for (int i = 0; i < 10; i++) {
            frames(LEFT, 4);
            frames(0, 2);
            check(count(true) == 0, "no active emitter after stop");
        }
        frames(0, 66);
        check(count(false) == 0, "no residual trails");
    }

    private void checkDarkness(EntityRef source) {
        float r = engine.ambientRed(), g = engine.ambientGreen(), b = engine.ambientBlue();
        engine.setAmbientLight(0, 0, 0);
        // Compare the same frozen particles with and without ambient exemption.
        engine.update(0);
        engine.render();
        Pixmap lit = Pixmap.createFromFrameBuffer(0, 0, 1280, 720);
        try {
            if (Boolean.getBoolean("captureTrail"))
                PixmapIO.writePNG(ValidationFiles.file("trail/dark.png"), lit, 1, true);
            source.particles().setIgnoreAmbientLighting(false);
            engine.render();
            Pixmap dark = Pixmap.createFromFrameBuffer(0, 0, 1280, 720);
            try {
                int brighter = 0;
                for (int y = 280; y < 400; y++) for (int x = 440; x < 620; x++) {
                    if (((lit.getPixel(x, y) >>> 8) & 255) > ((dark.getPixel(x, y) >>> 8) & 255) + 10) brighter++;
                }
                check(brighter > 20, "trail remains visible at zero ambient light");
            } finally { dark.dispose(); }
        } finally {
            lit.dispose();
            source.particles().setIgnoreAmbientLighting(true);
            engine.setAmbientLight(r, g, b);
        }
    }

    private void limits() {
        float right = terrain.maxX() - camera.viewportWidth * camera.zoom / 2;
        MagePose pose = mage.transform();
        pose.setPosition(right - 2, camera.position.y);
        walk();
        frames(RIGHT, 3);
        check(pose.x() > camera.position.x && Math.abs(camera.position.x - right) < .001f,
            "trail continues past the camera limit");
        anchor(active(), 1, 0);
        pose.moveBy(terrain.maxX() - pose.footRadius() - 2 - pose.groundX(), 0);
        EntityRef source = walk();
        frames(RIGHT, 3);
        check(count(true) == 0 && !source.particles().isLooping(), "blocked walk stops");
        frames(RIGHT | UP, 4);
        anchor(active(), 0, 1);
        mage.update(DT, LEFT);
        mage.transform().setPosition(3500, 3500);
        sync(DT);
        check(count(true) == 0, "reposition is not walking");
        frames(0, 66);
    }

    private void interruptions() {
        walk();
        step(RIGHT, 0, 0);
        check(count(true) == 0, "zero delta");
        walk();
        sync(DT);
        check(count(true) == 0, "no stale step");
        EntityRef paused = walk();
        frames(RIGHT, 8);
        int before = particles(paused);
        mage.suspend();
        sync(0);
        sync(0);
        check(count(true) == 0 && particles(paused) == before, "focus loss freezes tail");
        step(RIGHT, 0, DT);
        check(count(true) == 0, "held keys wait for release");
        step(0, 0, DT);
        EntityRef hurt = walk();
        check(mage.receiveHit(1, 0) && !hurt.particles().isLooping(), "hit stops emission immediately");
        float x = mage.transform().x();
        frames(RIGHT, 3);
        check(mage.transform().x() > x && count(true) == 0, "no trail during recoil");
        frames(0, 66);
        for (int action : new int[]{ROTATION, SPELL, INCANTATION}) {
            walk();
            step(RIGHT, action, DT);
            frames(RIGHT, 4);
            check(count(true) == 0, "exclusive action " + action);
            mage.cancelAction();
            step(0, 0, DT);
        }
        frames(0, 66);
        check(count(false) == 0, "no trail after action interruptions");
    }

    private void anchor(EntityRef source, float dx, float dy) {
        Vector2 expected = new Vector2(dx, dy).nor().scl(-14).add(mage.transform().groundX(), mage.transform().groundY() + 30);
        engine.api().layers().convertPoint(mage.actor().renderOrder().layerIndex(), mage.effects().groundLayer(), expected);
        check(expected.epsilonEquals(source.transform().x(), source.transform().y(), .01f), "robe anchor " + dx + "," + dy);
    }

    private int particles(EntityRef source) {
        int n = 0;
        for (ParticleEmitter emitter : source.particles().prepareEffect().getEmitters()) n += emitter.getActiveCount();
        return n;
    }

    private EntityRef walk() {
        step(RIGHT, 0, DT);
        return active();
    }

    private EntityRef active() {
        check(count(true) == 1, "exactly one active trail");
        return engine.api().entities().requireEntityId(activeId);
    }

    private int activeId;
    private int count(boolean emittingOnly) {
        IntBag ids = engine.getWorld().getAspectSubscriptionManager().get(Aspect.all(ParticleEmitterComponent.class)).getEntities();
        int n = 0;
        for (int i = 0; i < ids.size(); i++) {
            int id = ids.get(i);
            ParticleEmitterComponent c = engine.getWorld().getMapper(ParticleEmitterComponent.class).get(id);
            if (!MageEffects.TRAIL.equals(c.effectPath) || (emittingOnly && !c.looping)) continue;
            if (c.looping) activeId = id;
            n++;
        }
        return n;
    }

    private void frames(int keys, int n) {
        for (int i = 0; i < n; i++) step(keys, 0, DT);
    }

    private void step(int keys, int buttons, float dt) {
        mage.update(dt, keys, buttons);
        sync(dt);
    }

    private void sync(float dt) {
        follow.sync();
        mage.syncEffects();
        ScreenUtils.clear(.035f, .065f, .055f, 1);
        engine.update(dt);
        engine.render();
    }

    private void capture() {
        for (int i = 0; i < 300; i++) {
            int keys = i < 60 ? RIGHT : i < 126 ? DOWN : i < 144 ? 0 : i < 222 ? LEFT | DOWN : 0;
            step(keys, 0, DT);
            if (i % 2 == 0) continue;
            Pixmap p = Pixmap.createFromFrameBuffer(0, 0, 1280, 720);
            try {
                PixmapIO.writePNG(ValidationFiles.file(String.format("trail/frames/%03d.png", i / 2)), p, 1, true);
            } finally { p.dispose(); }
        }
    }

    private void check(boolean ok, String message) {
        assertions++;
        if (!ok) throw new AssertionError(message);
    }

    @Override public void dispose() {
        if (mage != null) mage.dispose();
        if (engine != null) engine.dispose();
    }
}
