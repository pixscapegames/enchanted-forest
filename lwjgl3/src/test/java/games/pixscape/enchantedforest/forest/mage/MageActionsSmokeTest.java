package games.pixscape.enchantedforest.forest.mage;

import games.pixscape.runtime.api.ParticleSource;
import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.ScreenUtils;
import games.pixscape.enchantedforest.ValidationFiles;
import games.pixscape.enchantedforest.forest.ForestTestSupport;
import games.pixscape.enchantedforest.forest.animation.AnimationSpeed;
import games.pixscape.enchantedforest.forest.terrain.ForestBounds;
import games.pixscape.runtime.api.CameraAPI;
import games.pixscape.enchantedforest.forest.view.GameHud;
import games.pixscape.enchantedforest.scene.GameProgress;
import games.pixscape.runtime.api.AnimationClipInfo;
import games.pixscape.runtime.api.AnimationDefinition;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.component.AssetRefComponent;
import games.pixscape.runtime.component.ParticleEmitterComponent;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.loading.SceneLoadHandle;
import games.pixscape.runtime.particle.ParticleEffect;
import games.pixscape.runtime.particle.ParticleEmitter;
import games.pixscape.runtime.particle.ParticleEmitter.ScaledNumericValue;
import games.pixscape.runtime.render.VfxRenderState;

import java.util.Arrays;

import static games.pixscape.enchantedforest.forest.mage.MageActions.*;
import static games.pixscape.enchantedforest.forest.mage.MageLocomotion.*;

/** Real exported assets, GL renderer, pooled particle lifecycle, and action integration. */
public final class MageActionsSmokeTest extends ApplicationAdapter {
    private final GameProgress progress = new GameProgress();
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
        loading = engine.beginLoadScene(ForestTestSupport.sceneName());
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
            near(vortex.animation().fps(), engine.api().animations().definition("vortex").fps(), "authored vortex rate");
            near(mage.animation().fps(), engine.api().animations().definition("mage_rotation").fps(), "authored rotation rate");
            expect("mage_rotation");
            float x = controller.transform().x(), y = controller.transform().y();
            step(LEFT, ROTATION, .4f);
            near(controller.transform().x(), x - MageController.MOVE_SPEED * .4f, "rotation can be steered left");
            near(controller.transform().y(), y, "horizontal rotation movement preserves Y");
            expect("mage_rotation");
            near(mage.animation().stateTime(), MageActions.rotationTime(.4f) * AnimationSpeed.mage(), "mage uses accelerating rotation clock");
            near(vortex.animation().stateTime(), mage.animation().stateTime(), "vortex uses the same accelerating clock");
            near(vortex.transform().x(), controller.transform().groundX(), "vortex tracks this step's X");
            near(vortex.transform().y(), controller.transform().groundY() - 16, "vortex tracks this step's feet");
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
            for (int i = 0; i < 4; i++) {
                sameCurve(nativeRight.getEmitters().get(i).getAngle(), nativeLeft.getEmitters().get(i).getAngle(), true);
            }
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

            checkSpellCalibration();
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
            check(!controller.rotationContactActive(), "a hit immediately cancels rotation contact");
            step(0, 0, .1f); expect("mage_hurt");
            check(!controller.effects().hasVortex() && !mage.sprite().flipX(), "vortex removed, opposite hurt facing correct");
            step(0, 0, .6f);

            step(0, 0, 0);
            step(0, ROTATION, 0);
            vortex = engine.api().entities().requireEntityId(controller.effects().vortexEntityId());
            controller.cancelAction();
            step(0, 0, 0);
            check(!vortex.exists(), "cancellation removes vortex");
            checkActionFacing();
            checkInterruptionsAndRecovery();
            checkAttachedEffectsAtEdge();
            step(0, ROTATION, 0);
            vortex = engine.api().entities().requireEntityId(controller.effects().vortexEntityId());
            mage.remove();
            engine.update(0); engine.render();
            controller.update(0, 0, 0);
            engine.update(0); engine.render();
            check(!vortex.exists(), "mage destruction removes vortex");

            controller.dispose();
            loading = engine.beginLoadScene(ForestTestSupport.sceneName());
            while (!loading.isReady() && !loading.isFailed()) loading.update();
            if (loading.isFailed()) throw new IllegalStateException("Reload failed", loading.failure());
            setupMage();
            step(0, ROTATION, 0);
            vortex = engine.api().entities().requireEntityId(controller.effects().vortexEntityId());
            controller.dispose();
            engine.update(0); engine.render();
            check(!vortex.exists(), "scene-controller disposal removes vortex");
            controller = new MageController(engine);
            new GameHud(engine, controller, progress);
            MageInput keyboard = new MageInput(key -> key == Keys.I, System::nanoTime);
            MageInput backspace = new MageInput(key -> key == Keys.BACKSPACE, System::nanoTime);
            step(0, backspace.read(null, true).buttons, .01f);
            check(controller.effects().starsEntityId() < 0, "Backspace does not start a chant");
            for (int facing : new int[]{RIGHT, LEFT}) {
                controller.cancelAction(); step(0, 0, 0); step(facing, 0, 0);
                float chantX = controller.transform().x(), chantY = controller.transform().y();
                int score = progress.gold();
                step(0, keyboard.read(null, true).buttons, 0);
                expect("mage_incantations");
                EntityRef stars = engine.api().entities().requireEntityId(controller.effects().starsEntityId());
                EntityRef waves = engine.api().entities().requireEntityId(controller.effects().wavesEntityId());
                check(stars.entityId() != waves.entityId(), "incantation owns two independent emissions");
                check(waves != null && waves.particles().isLooping(), "ground waves repeat throughout incantation");
                check(waves.renderOrder().layerIndex() == controller.effects().groundLayer(), "waves use ground effects layer");
                check(waves.transform().y() < controller.transform().y() - 60, "waves originate at mage's feet");
                check(stars != null && stars.particles().isLooping(), "stars are a continuous action-owned effect");
                check(stars.renderOrder().layerIndex() > mage.renderOrder().layerIndex(), "stars draw in front of hands");
                // Hand offsets from the (64, 85) pivot in the exported 128x170 frames.
                int[] palmX = {27, 27, 35, 43, 44, 30, 27, 27};
                int[] palmY = {12, 19, 23, 27, 32, 21, 13, 12};
                int seen = 0;
                for (int i = 0; i < 100; i++) {
                    step(facing, keyboard.read(null, true).buttons, .01f);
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
                controller.transform().moveBy(30, 15);
                step(0, keyboard.read(null, true).buttons, 0);
                near(stars.transform().x(), starsX + 30, "stars follow external movement X");
                near(stars.transform().y(), starsY + 15, "stars follow external movement Y");
                near(waves.transform().x(), waveX + 30, "waves follow mage X");
                near(waves.transform().y(), waveY + 15, "waves follow mage Y");
                for (int i = 100; i < 499; i++) step(0, keyboard.read(null, true).buttons, .01f);
                check(waves.exists(), "waves persist until five seconds despite short authored emission duration");
                check(stars.exists(), "stars remain alive past authored three-second emitter duration until five seconds");
                step(0, keyboard.read(null, true).buttons, .02f);
                check(controller.effects().starsEntityId() < 0 && !stars.exists(), "five seconds remove stars completely");
                check(controller.effects().wavesEntityId() < 0 && !waves.exists(), "five seconds remove ground waves completely");
                step(0, keyboard.read(null, true).buttons, .1f);
                check(controller.effects().starsEntityId() < 0 && progress.gold() == score, "held key cannot restart or award points");
            }
            step(0, 0, 0); step(0, keyboard.read(null, true).buttons, .1f);
            EntityRef interruptedStars = engine.api().entities().requireEntityId(controller.effects().starsEntityId());
            EntityRef interruptedWaves = engine.api().entities().requireEntityId(controller.effects().wavesEntityId());
            controller.receiveHit(1, 0); step(0, 0, 0);
            check(!interruptedStars.exists() && controller.incantationStep() == 0, "hurt cleans stars and releases enemies");
            check(!interruptedWaves.exists(), "interruption removes ground waves too");
            controller.cancelAction(); step(0, 0, 0); step(0, INCANTATION, .1f);
            EntityRef disposedWaves = engine.api().entities().requireEntityId(controller.effects().wavesEntityId());
            controller.dispose(); engine.update(0); engine.render();
            check(!disposedWaves.exists(), "disposal removes ground waves");
            checkIncantationLifetime();
            System.out.println("MageActionsSmokeTest: " + assertions + " assertions passed");
        } finally { Gdx.app.exit(); }
    }

    private void checkActionFacing() {
        MageIntent intent = new MageIntent();
        controller.update(0, intent.set(RIGHT, 0));
        check(controller.canStartAction(), "free to cast");
        controller.update(0, intent.set(LEFT, SPELL));
        check(!controller.canStartAction() && !mage.sprite().flipX(), "simultaneous Left does not redirect a spell");
        controller.cancelAction();
        step(0, 0, 0);
        step(RIGHT, 0, 0);
        step(LEFT, STAFF, 1);
        check(controller.staffImpactDirection() == -1, "staff takes the new horizontal direction immediately");
        step(0, 0, 0);
        step(RIGHT | LEFT, STAFF, 1);
        check(controller.staffImpactDirection() == -1, "opposite directions preserve the last staff side");
        step(0, 0, 0);
    }

    private void checkInterruptionsAndRecovery() {
        step(RIGHT, 0, .05f);
        step(UP, 0, .03f);
        expect("mage_rot_up");
        float x = controller.transform().x(), y = controller.transform().y();
        step(LEFT, STAFF, 0);
        step(UP, 0, .1f);
        step(UP, SPELL, 1);
        expect("mage_walk_up");
        check(controller.transform().x() == x && controller.transform().y() == y,
            "the end of a strike restores walking without moving or resuming the pivot");
        check(controller.staffImpactDirection() == -1, "skipped staff marker uses the locked direction");
        step(UP, SPELL, .01f);
        check(controller.transform().y() > y && controller.canStartAction(),
            "movement resumes on the next step without a queued spell");

        step(0, 0, 0);
        step(LEFT, STAFF, .01f);
        check(controller.receiveHit(1, 0), "hit interrupts wind-up");
        step(0, 0, 1);
        check(controller.staffImpactDirection() == 0, "interrupted wind-up cannot hit");
        step(0, 0, 0);
        float fps = engine.api().animations().definition("mage_baton").fps() * AnimationSpeed.mage();
        step(RIGHT, STAFF, STAFF_CONTACT_FRAME / fps);
        check(mage.animation().frame() == STAFF_CONTACT_FRAME, "staff displays its contact frame");
        check(controller.receiveHit(-1, 0) && controller.staffImpactDirection() == 1,
            "all enemies can read a published strike even after a hit");
        step(0, 0, 1);
        check(controller.staffImpactDirection() == 0, "a published strike expires on the next step");

        step(0, 0, 0);
        int shots = controller.effects().totalEmissions;
        step(0, SPELL, releaseTime());
        check(controller.receiveHit(1, 0) && controller.effects().activeSpellCount() == 1,
            "interrupting the recovery leaves an emitted spell alive");
        step(0, 0, 1);
        step(0, 0, 0);
        check(controller.effects().totalEmissions == shots + 1, "recovery cannot re-emit the spell");
    }

    private void checkAttachedEffectsAtEdge() {
        ForestBounds terrain = ForestBounds.fromGround(engine);
        MagePose pose = controller.transform();
        MageEffects effects = controller.effects();
        CameraAPI camera = ForestTestSupport.follow(engine, terrain, pose);
        pose.setPosition(terrain.maxX(), terrain.minY());
        Vector2 expected = new Vector2();
        EntityRef previous = null;
        for (int i = 0; i < 6; i++) {
            // Release and restart before the previous deletion has been published.
            controller.update(0, 0, 0);
            controller.update(i % 2 == 0 ? .25f : 0, RIGHT | DOWN, ROTATION);
            camera.sync();
            controller.syncEffects();
            engine.update(0);
            engine.render();
            check(pose.x() > engine.getCamera().position.x, "mage remains off center");
            check(previous == null || !previous.exists(), "an old vortex cannot follow a new spin");
            EntityRef vortex = engine.api().entities().requireEntityId(effects.vortexEntityId());
            expected.set(pose.groundX(), pose.groundY() - 16);
            engine.api().layers().convertPoint(pose.layer(), effects.groundLayer(), expected);
            near(vortex.transform().x(), expected.x, "clamped vortex X on its first frame");
            near(vortex.transform().y(), expected.y, "clamped vortex Y on its first frame");
            near(vortex.animation().stateTime(), mage.animation().stateTime(), "fresh spin clock");
            controller.cancelAction();
            check(!effects.hasVortex(), "cancel detaches the vortex immediately");
            previous = vortex;
        }
        step(RIGHT, 0, 0);
        step(0, INCANTATION, .25f);
        EntityRef waves = engine.api().entities().requireEntityId(effects.wavesEntityId());
        near(waves.transform().x(), expected.x, "waves share the vortex ground anchor");
        near(waves.transform().y(), expected.y, "waves use the final foot position");
        EntityRef stars = engine.api().entities().requireEntityId(effects.starsEntityId());
        check(mage.animation().frame() == 5, "first step can skip the initial hand pose");
        expected.set(pose.x() + 30, pose.y() + 21);
        engine.api().layers().convertPoint(pose.layer(), effects.spellLayer(), expected);
        near(stars.transform().x(), expected.x, "stars start at the displayed hand X");
        near(stars.transform().y(), expected.y, "stars start at the displayed hand Y");
        controller.cancelAction();
        step(0, 0, 0);
        check(!previous.exists() && !stars.exists() && !waves.exists(), "no residual attached effects");
    }

    private void checkSpellCalibration() {
        ParticleEffect original = new ParticleEffect();
        original.loadEmitters(Gdx.files.internal(PixscapeEngine.RUNTIME_DIR_NAME + "/effects/" + MageEffects.SPELL_EFFECT));
        try {
            ParticleSource shots = engine.api().particles().createSource(MageEffects.SPELL_EFFECT);
            long token = shots.oneshot(0, 0);
            ParticleEffect copy = engine.api().entities().requireEntityId(shots.entityId(token)).particles().prepareEffect();
            try {
                check(original.getEmitters().size == 4 && copy.getEmitters().size == 4, "four spell emitters");
                for (int i = 0; i < 4; i++) {
                    ParticleEmitter raw = original.getEmitters().get(i), ready = copy.getEmitters().get(i);
                    check(raw.getName().equals(ready.getName()), "emitter order");
                    sameCurve(raw.getAngle(), ready.getAngle(), false);
                    sameCurve(raw.getVelocity(), ready.getVelocity(), false);
                    sameCurve(raw.getLife(), ready.getLife(), false);
                    sameCurve(raw.getXScale(), ready.getXScale(), false);
                    check(raw.getDuration().getLowMin() == ready.getDuration().getLowMin()
                        && raw.getDuration().getLowMax() == ready.getDuration().getLowMax(), "duration range");
                }
                ParticleEmitter cyan = original.findEmitter("Eclairs_cyan");
                SpellCalibration spell = controller.effects().spell();
                check(spell.speed() == (cyan.getVelocity().getHighMin() + cyan.getVelocity().getHighMax()) / 2f
                    && spell.endSpeed() == cyan.getVelocity().getScaling()[1], "collision speed and final multiplier");
                near(spell.life() * 1000, (cyan.getLife().getHighMin() + cyan.getLife().getHighMax()) / 2f, "life ms");
                near(spell.emission() * 1000, (cyan.getDuration().getLowMin() + cyan.getDuration().getLowMax()) / 2f, "duration ms");
                check(spell.halfLength() == (cyan.getXScale().getHighMin() + cyan.getXScale().getHighMax()) / 4f, "half length");
                for (int pass = 0; pass < 4; pass++) {
                    boolean left = pass % 2 == 0;
                    shots.mirroredX(token, left);
                    for (int i = 0; i < 4; i++) {
                        ScaledNumericValue angle = copy.getEmitters().get(i).getAngle();
                        sameCurve(original.getEmitters().get(i).getAngle(), angle, left);
                        // Mutating a destination must not corrupt the next acquisition.
                        angle.getScaling()[0] += 1;
                        angle.getTimeline()[0] += 1;
                        angle.setRelative(!angle.isRelative());
                    }
                }
            } finally {
                shots.remove(token);
            }
        } finally {
            original.dispose();
        }
    }

    private void sameCurve(ScaledNumericValue raw, ScaledNumericValue actual, boolean mirror) {
        float base = raw.isRelative() ? 0 : 180;
        check(actual.isActive() == raw.isActive() && actual.isRelative() == raw.isRelative()
            && Arrays.equals(raw.getScaling(), actual.getScaling()) && Arrays.equals(raw.getTimeline(), actual.getTimeline()),
            "unchanged activation, relative flag, scale and timeline");
        check(actual.getLowMin() == (mirror ? 180 - raw.getLowMax() : raw.getLowMin())
            && actual.getLowMax() == (mirror ? 180 - raw.getLowMin() : raw.getLowMax())
            && actual.getHighMin() == (mirror ? base - raw.getHighMax() : raw.getHighMin())
            && actual.getHighMax() == (mirror ? base - raw.getHighMin() : raw.getHighMax()), "authored or mirrored ranges");
    }

    private void checkIncantationLifetime() {
        setupMage();
        step(0, INCANTATION, .1f);
        MageController retired = controller;
        EntityRef oldStars = engine.api().entities().requireEntityId(retired.effects().starsEntityId());
        EntityRef oldWaves = engine.api().entities().requireEntityId(retired.effects().wavesEntityId());
        engine.loadScene(ForestTestSupport.sceneName());
        setupMage();
        step(0, INCANTATION, .1f);
        EntityRef stars = engine.api().entities().requireEntityId(controller.effects().starsEntityId());
        EntityRef waves = engine.api().entities().requireEntityId(controller.effects().wavesEntityId());
        retired.dispose();
        step(0, INCANTATION, .1f);
        check(!oldStars.exists() && !oldWaves.exists() && stars.exists() && waves.exists(), "tokens are scene-local");
        mage.remove();
        engine.update(0);
        engine.render(); // processWorld publishes the deferred removal.
        check(!mage.exists(), "target removal published before controller update");
        step(0, 0, 0);
        check(!stars.exists() && !waves.exists(), "mage removal cancels both incantation emissions");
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
        int releaseSteps = (int) Math.ceil(releaseTime() * 60);
        for (int i = 0; i < releaseSteps; i++) step(0, SPELL, 1f / 60);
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

    private float releaseTime() {
        AnimationDefinition spell = engine.api().animations().definition("mage_spell");
        check(MageEffects.RELEASE_FRAME == 4 && spell.fps() == 12f, "authored release marker and rate");
        return 4f / (12f * AnimationSpeed.mage());
    }

    private float spellDuration() {
        AnimationDefinition spell = engine.api().animations().definition("mage_spell");
        AnimationClipInfo clip = spell.defaultClipInfo();
        check(clip.start() == 0 && clip.end() == 7, "authored spell bounds");
        return 8f / (spell.fps() * AnimationSpeed.mage());
    }

    private void step(int keys, int buttons, float dt) {
        controller.update(dt, keys, buttons);
        controller.syncEffects();
        ScreenUtils.clear(.035f, .065f, .055f, 1);
        engine.update(dt);
        engine.render();
    }
    private void snapshot(String name) {
        Pixmap pixmap = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        PixmapIO.writePNG(ValidationFiles.file(name + ".png"), pixmap, -1, true);
        pixmap.dispose();
    }
    private void expect(String name) {
        int id = engine.getWorld().getMapper(AssetRefComponent.class).get(mage.entityId()).assetId;
        AnimationDefinition expected = engine.api().animations().definition(name);
        check(id == expected.assetId(), "expected animation " + name);
        AnimationDefinition active = engine.api().animations().definition(mage.sprite().assetId());
        AnimationClipInfo selected = active.clipInfo(mage.animation().clip());
        check(selected != null && selected == expected.defaultClipInfo(), "expected default clip of " + name);
    }
    private void near(float a, float b, String message) { check(Math.abs(a - b) < .01f, message + ": " + a + " vs " + b); }
    private void check(boolean ok, String message) { assertions++; if (!ok) throw new AssertionError(message); }
    @Override public void dispose() { if (controller != null) controller.dispose(); if (engine != null) engine.dispose(); }
}
