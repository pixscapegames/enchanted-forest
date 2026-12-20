package games.pixscape.enchantedforest;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.utils.ScreenUtils;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.api.ParticleRef;
import games.pixscape.runtime.component.AssetRefComponent;
import games.pixscape.runtime.component.ParticleEmitterComponent;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.loading.SceneLoadHandle;
import games.pixscape.runtime.render.VfxRenderState;
import games.pixscape.runtime.particle.ParticleEffect;

import static games.pixscape.enchantedforest.MageActions.*;
import static games.pixscape.enchantedforest.MageLocomotion.*;

/** Real exported assets, GL renderer, pooled particle lifecycle, and action integration. */
public final class MageActionsSmokeTest extends ApplicationAdapter {
    private PixscapeEngine engine;
    private SceneLoadHandle loading;
    private MageController controller;
    private EntityRef mage;
    private int assertions;

    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration c = new Lwjgl3ApplicationConfiguration();
        c.setTitle("Enchanted Forest - mage actions integration check");
        c.setWindowedMode(1280, 720);
        c.setOpenGLEmulation(Lwjgl3ApplicationConfiguration.GLEmulation.GL30, 3, 2);
        new Lwjgl3Application(new MageActionsSmokeTest(), c);
    }

    @Override public void create() {
        OrthographicCamera camera = new OrthographicCamera(1280, 720);
        camera.zoom = .65f;
        camera.update();
        engine = new PixscapeEngine().setWorldCamera(camera);
        engine.loadProject(Gdx.files.internal("."));
        loading = engine.beginLoadScene(EnchantedForestGame.SCENE);
    }

    @Override public void render() {
        loading.update();
        if (loading.isFailed()) throw new IllegalStateException("Scene failed", loading.failure());
        if (!loading.isReady()) return;
        try {
            setupMage();
            // Exercise action creation even before the first normal world render.
            step(0, ROTATION, 0);
            check(controller.effects().hasVortex(), "one vortex created at start");
            EntityRef vortex = engine.api().entities().requireEntityId(controller.effects().vortexEntityId());
            check(vortex.renderOrder().layerIndex() < mage.renderOrder().layerIndex(), "vortex below mage");
            near(vortex.animation().fps(), engine.getAnimationRegistry().getByName("vortex").fps(), "authored vortex rate");
            near(mage.animation().fps(), engine.getAnimationRegistry().getByName("mage_rotation").fps(), "authored rotation rate");
            expect("mage_rotation");
            float x = controller.transform().x(), y = controller.transform().y();
            step(LEFT, ROTATION, .4f);
            near(controller.transform().x(), x - MageController.MOVE_SPEED * .4f, "rotation can be steered left");
            near(controller.transform().y(), y, "horizontal rotation movement preserves Y");
            expect("mage_rotation");
            near(mage.animation().stateTime(), MageActions.rotationTime(.4f) * AnimationSpeed.MAGE, "mage uses accelerating rotation clock");
            near(vortex.animation().stateTime(), mage.animation().stateTime(), "vortex uses the same accelerating clock");
            float diagonalX = controller.transform().x(), diagonalY = controller.transform().y();
            step(RIGHT | UP, ROTATION, .1f);
            near((float) Math.hypot(controller.transform().x() - diagonalX, controller.transform().y() - diagonalY),
                MageController.MOVE_SPEED * .1f, "diagonal spin movement is normalized");
            expect("mage_rotation");
            snapshot("mage-vortex");
            float vx = vortex.transform().x(), vy = vortex.transform().y();
            controller.transform().moveBy(30, 15);
            step(0, ROTATION, 0);
            near(vortex.transform().x(), vx + 30, "vortex follows external displacement X");
            near(vortex.transform().y(), vy + 15, "vortex follows external displacement Y");
            controller.suspend();
            float time = mage.animation().stateTime();
            step(0, 0, 0);
            near(mage.animation().stateTime(), time, "paused action time stays fixed");
            step(0, ROTATION, 4.49f);
            check(vortex.exists(), "vortex still present before 5 seconds");
            step(0, ROTATION, .011f);
            check(!controller.effects().hasVortex() && !vortex.exists(), "vortex removed at 5 seconds");
            step(0, ROTATION, .2f);
            expect("mage_idle");
            check(!controller.effects().hasVortex(), "held Enter never restarts");

            controller.transform().setPosition(x, y);
            cast(RIGHT, "mage-spell-right");
            EntityRef right = engine.api().entities().requireEntityId(controller.effects().spellEntityId(0));
            float rightX = right.transform().x(), rightY = right.transform().y();
            int count = controller.effects().totalEmissions;
            step(LEFT, SPELL, .1f);
            near(right.transform().x(), rightX, "existing spell source stays fixed");
            check(controller.effects().totalEmissions == count, "held Space emits once");
            step(LEFT, SPELL, spellDuration() - releaseTime() - .15f + .01f);
            expect("mage_right");
            check(mage.sprite().flipX(), "current held left resumes after spell");
            step(0, SPELL, .1f);
            check(controller.effects().totalEmissions == count, "held Space cannot repeat after completion");
            step(0, 0, 1);
            step(0, 0, 0);
            check(controller.effects().activeSpellCount() == 0 && !right.exists(), "completed particles automatically removed");
            cast(LEFT, "mage-spell-left");
            EntityRef left = engine.api().entities().requireEntityId(controller.effects().spellEntityId(0));
            near(left.transform().x() + rightX, 2 * controller.transform().x(), "mirrored spell origins");
            check(Math.abs(left.transform().y() - rightY) < .2f, "left hand height matches right");
            ParticleEmitterComponent lc = engine.getWorld().getMapper(ParticleEmitterComponent.class).get(left.entityId());
            check(lc.effectPath.equals(MageEffects.SPELL_EFFECT), "left uses the same base effect resource");
            ParticleEffect nativeLeft = left.particles().prepareEffect();
            near(nativeLeft.findEmitter("Eclairs_cyan").getAngle().getHighMin(), 169, "left cyan emitter points left");
            controller.effects().emit(false, 0);
            EntityRef simultaneousRight = engine.api().entities().requireEntityId(controller.effects().spellEntityId(controller.effects().activeSpellCount() - 1));
            ParticleEffect nativeRight = simultaneousRight.particles().prepareEffect();
            check(nativeLeft != nativeRight, "simultaneous shots own separate native instances");
            near(nativeRight.findEmitter("Eclairs_cyan").getAngle().getHighMin(), -11, "right cyan emitter preserves authored direction");
            near(nativeLeft.findEmitter("Eclairs_cyan").getAngle().getHighMin(), 169, "right shot cannot change active left shot");
            step(0, 0, spellDuration() - releaseTime() - .05f + .01f);
            // A new right cast must not change an already active left instance.
            step(RIGHT, 0, 0);
            step(0, SPELL, 0);
            check(lc.effectPath.equals(MageEffects.SPELL_EFFECT), "new cast keeps the single base resource");
            controller.cancelAction();
            count = controller.effects().totalEmissions;
            step(0, 0, 1);
            check(controller.effects().totalEmissions == count, "cancelled cast has no late emission");

            // Reuse the same pooled instances repeatedly, explicitly setting BOTH directions.
            ParticleEffect previousPooled = null;
            boolean reused = false;
            for (int i = 0; i < 6; i++) {
                boolean toLeft = i % 2 == 0;
                controller.effects().emit(toLeft, 0);
                EntityRef shot = engine.api().entities().requireEntityId(controller.effects().spellEntityId(controller.effects().activeSpellCount() - 1));
                ParticleEffect nativeShot = shot.particles().prepareEffect();
                reused |= nativeShot == previousPooled;
                near(nativeShot.findEmitter("Eclairs_cyan").getAngle().getLowMin(), toLeft ? 180 : 0,
                    "pool acquisition resets low angle for requested direction");
                near(nativeShot.findEmitter("Ramifications_violettes").getAngle().getHighMin(), toLeft ? 158 : -22,
                    "all moving emitters follow requested direction");
                step(0, 0, .05f);
                assertTravel(shot, toLeft);
                previousPooled = nativeShot; // Identity only; never dereference after release.
                step(0, 0, 1);
            }
            check(reused, "test exercised real reuse from the same effect pool");
            count = controller.effects().totalEmissions;

            step(UP, 0, .01f);
            expect("mage_rot_up");
            step(0, SPELL, 0);
            expect("mage_spell");
            check(!mage.sprite().flipX(), "vertical cast uses last horizontal side");
            step(0, SPELL, 1);
            check(controller.effects().totalEmissions == count + 1, "large delta crossing release and end still emits");
            expect("mage_idle");

            step(0, 0, 0); step(0, SPELL, .1f);
            count = controller.effects().totalEmissions;
            float recoilX = controller.transform().x();
            check(controller.receiveHit(1, 0), "impact interrupts spell before release");
            step(LEFT, SPELL, .11f); expect("mage_hurt");
            check(mage.sprite().flipX(), "hurt faces the attacker on the left");
            check(!controller.receiveHit(-1, 0), "repeated hit cannot restart hurt");
            controller.suspend();
            float pausedX = controller.transform().x();
            step(LEFT, SPELL, 0); expect("mage_hurt");
            near(controller.transform().x(), pausedX, "pause freezes recoil");
            step(LEFT, SPELL, .12f); expect("mage_hurt");
            near(controller.transform().x(), recoilX + 80, "80 pixel recoil overrides held opposite arrow");
            step(LEFT, SPELL, .45f); expect("mage_right");
            check(controller.effects().totalEmissions == count, "interrupted spell never emits later");
            step(LEFT, SPELL, .1f);
            check(controller.transform().x() < recoilX + 80 && controller.effects().totalEmissions == count,
                "arrows resume after hurt without queuing held spell");
            step(0, 0, 0); step(0, ROTATION, .1f);
            check(controller.receiveHit(-1, 0), "impact interrupts vortex");
            step(0, 0, .1f); expect("mage_hurt");
            check(!controller.effects().hasVortex() && !mage.sprite().flipX(), "vortex removed, opposite hurt facing correct");
            step(0, 0, .6f);

            step(0, 0, 0);
            step(0, ROTATION, 0);
            vortex = engine.api().entities().requireEntityId(controller.effects().vortexEntityId());
            controller.cancelAction();
            step(0, 0, 0);
            check(!vortex.exists(), "cancellation removes vortex");
            step(0, ROTATION, 0);
            vortex = engine.api().entities().requireEntityId(controller.effects().vortexEntityId());
            mage.remove();
            engine.update(0); engine.render();
            controller.update(0, 0, 0);
            engine.update(0); engine.render();
            check(!vortex.exists(), "mage destruction removes vortex");

            controller.dispose();
            loading = engine.beginLoadScene(EnchantedForestGame.SCENE);
            while (!loading.isReady() && !loading.isFailed()) loading.update();
            if (loading.isFailed()) throw new IllegalStateException("Reload failed", loading.failure());
            setupMage();
            step(0, ROTATION, 0);
            vortex = engine.api().entities().requireEntityId(controller.effects().vortexEntityId());
            controller.dispose();
            engine.update(0); engine.render();
            check(!vortex.exists(), "scene-controller disposal removes vortex");
            controller = new MageController(engine);
            new GameHud(engine, controller);
            for (int facing : new int[]{RIGHT, LEFT}) {
                controller.cancelAction(); step(0, 0, 0); step(facing, 0, 0);
                float chantX = controller.transform().x(), chantY = controller.transform().y();
                int score = controller.score();
                step(0, INCANTATION, 0);
                expect("mage_incantations");
                ParticleRef stars = controller.effects().stars();
                ParticleRef waves = controller.effects().waves();
                check(waves != null && waves.particles().isLooping(), "ground waves repeat throughout incantation");
                check(waves.entity().renderOrder().layerIndex() == controller.effects().groundLayer(), "waves use ground effects layer");
                check(waves.transform().y() < controller.transform().y() - 60, "waves originate at mage's feet");
                check(stars != null && stars.particles().isLooping(), "stars are a continuous action-owned effect");
                check(stars.entity().renderOrder().layerIndex() > mage.renderOrder().layerIndex(), "stars draw in front of hands");
                // Hand offsets from the (64, 85) pivot in the exported 128x170 frames.
                int[] palmX = {27, 27, 35, 43, 44, 30, 27, 27};
                int[] palmY = {12, 19, 23, 27, 32, 21, 13, 12};
                int seen = 0;
                for (int i = 0; i < 100; i++) {
                    step(facing, INCANTATION, .01f);
                    int frame = mage.animation().frame();
                    near(stars.transform().x() - chantX, facing == LEFT ? -palmX[frame] : palmX[frame], "stars X frame " + frame);
                    near(stars.transform().y() - chantY, palmY[frame], "stars Y frame " + frame);
                    if (frame == 4 && (seen & (1 << frame)) == 0)
                        snapshot(facing == LEFT ? "mage-incantation-left" : "mage-incantation-right");
                    seen |= 1 << frame;
                }
                check(seen == 0xff, "stars follow all eight incantation frames");
                near(controller.transform().x(), chantX, "mage stays stationary while incanting");
                near(controller.transform().y(), chantY, "incantation preserves Y");
                float starsX = stars.transform().x(), starsY = stars.transform().y();
                float waveX = waves.transform().x(), waveY = waves.transform().y();
                controller.transform().moveBy(30, 15); step(0, INCANTATION, 0); controller.syncEffects();
                near(stars.transform().x(), starsX + 30, "stars follow external movement X");
                near(stars.transform().y(), starsY + 15, "stars follow external movement Y");
                near(waves.transform().x(), waveX + 30, "waves follow mage X");
                near(waves.transform().y(), waveY + 15, "waves follow mage Y");
                for (int i = 100; i < 499; i++) step(0, INCANTATION, .01f);
                check(waves.entity().exists(), "waves persist until five seconds despite short authored emission duration");
                check(stars.entity().exists(), "stars remain alive past authored three-second emitter duration until five seconds");
                step(0, INCANTATION, .02f);
                check(controller.effects().stars() == null && !stars.entity().exists(), "five seconds remove stars completely");
                check(controller.effects().waves() == null && !waves.entity().exists(), "five seconds remove ground waves completely");
                step(0, INCANTATION, .1f);
                check(controller.effects().stars() == null && controller.score() == score, "held key cannot restart or award points");
            }
            step(0, 0, 0); step(0, INCANTATION, .1f);
            ParticleRef interruptedStars = controller.effects().stars();
            ParticleRef interruptedWaves = controller.effects().waves();
            controller.receiveHit(1, 0); step(0, 0, 0);
            check(!interruptedStars.entity().exists() && controller.incantationStep() == 0, "hurt cleans stars and releases enemies");
            check(!interruptedWaves.entity().exists(), "interruption removes ground waves too");
            controller.cancelAction(); step(0, 0, 0); step(0, INCANTATION, .1f);
            ParticleRef disposedWaves = controller.effects().waves();
            controller.dispose(); engine.update(0); engine.render();
            check(!disposedWaves.entity().exists(), "disposal removes ground waves");
            System.out.println("MageActionsSmokeTest: " + assertions + " assertions passed");
        } finally { Gdx.app.exit(); }
    }

    private void setupMage() {
        controller = new MageController(engine);
        mage = engine.api().entities().requireName("mage");
        engine.getCamera().position.set(controller.transform().x(), controller.transform().y(), 0);
        engine.getCamera().update();
    }

    private void cast(int side, String screenshot) {
        step(side, 0, 0);
        step(0, SPELL, 0);
        float x = controller.transform().x(), y = controller.transform().y();
        for (int i = 0; i < (int) Math.ceil(releaseTime() * 60); i++) step(0, SPELL, 1f / 60);
        expect("mage_spell");
        check(mage.animation().frame() == MageEffects.RELEASE_FRAME, "release frame visible at marker");
        near(controller.transform().x(), x, "spell freezes X");
        near(controller.transform().y(), y, "spell freezes Y");
        EntityRef effect = engine.api().entities().requireEntityId(controller.effects().spellEntityId(controller.effects().activeSpellCount() - 1));
        check(effect.renderOrder().layerIndex() > mage.renderOrder().layerIndex(), "spell in air above mage");
        near(effect.transform().x() - x, side == LEFT ? -43 : 43, "spell X at fingertip flash");
        near(effect.transform().y() - y, 23, "spell Y at fingertip flash");
        snapshot(screenshot);
        step(0, SPELL, .05f);
        assertTravel(effect, side == LEFT);
    }

    private void assertTravel(EntityRef effect, boolean left) {
        VfxRenderState vfx = engine.getVfxState();
        boolean outward = false;
        for (int i = 0; i < vfx.activeCount; i++) {
            if (vfx.sourceEmitter[i] == effect.entityId()) {
                float cx = (vfx.x1[i] + vfx.x2[i] + vfx.x3[i] + vfx.x4[i]) * .25f;
                if ((cx - effect.transform().x()) * (left ? -1 : 1) > 40) outward = true;
                check((cx - effect.transform().x()) * (left ? -1 : 1) > -15, "no particle travels backward");
            }
        }
        check(outward, "particles actually travel toward requested side");
    }

    private float releaseTime() { return MageEffects.RELEASE_FRAME / (engine.getAnimationRegistry().getByName("mage_spell").fps() * AnimationSpeed.MAGE); }
    private float spellDuration() {
        games.pixscape.runtime.animation.AnimationDef d = engine.getAnimationRegistry().getByName("mage_spell");
        return (Math.abs(d.clip(d.currentClip()).end() - d.clip(d.currentClip()).start()) + 1) / (d.fps() * AnimationSpeed.MAGE);
    }
    private void step(int keys, int buttons, float dt) {
        controller.update(dt, keys, buttons);
        ScreenUtils.clear(.035f, .065f, .055f, 1);
        engine.update(dt);
        engine.render();
    }
    private void snapshot(String name) {
        Pixmap pixmap = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        PixmapIO.writePNG(Gdx.files.local("../validation/local/" + name + ".png"), pixmap, -1, true);
        pixmap.dispose();
    }
    private void expect(String name) {
        int id = engine.getWorld().getMapper(AssetRefComponent.class).get(mage.entityId()).assetId;
        check(id == engine.getAnimationRegistry().getByName(name).assetId(), "expected clip " + name);
    }
    private void near(float a, float b, String message) { check(Math.abs(a - b) < .01f, message + ": " + a + " vs " + b); }
    private void check(boolean ok, String message) { assertions++; if (!ok) throw new AssertionError(message); }
    @Override public void dispose() { if (controller != null) controller.dispose(); if (engine != null) engine.dispose(); }
}
