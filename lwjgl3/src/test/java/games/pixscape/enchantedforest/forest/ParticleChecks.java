package games.pixscape.enchantedforest.forest;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.sun.management.ThreadMXBean;
import games.pixscape.runtime.api.ActionDefinition;
import games.pixscape.runtime.api.ActionTarget;
import games.pixscape.runtime.api.ActionsAPI;
import games.pixscape.runtime.api.ParticleSource;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.particle.ParticleEffect;
import games.pixscape.runtime.particle.ParticleEmitter;

import java.lang.management.ManagementFactory;

import static games.pixscape.runtime.api.ParticleSource.Parameter.*;

/** Desktop checks use real sprites and real pool loans. Only the Runtime returns a loan. */
final class ParticleChecks {
    private final PixscapeEngine engine;
    private final ParticleSource shots;
    private final ActionsAPI actions;
    private final ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
    private final long thread = Thread.currentThread().getId();
    private final long[] burst = new long[12];
    private final Vector2 destination = new Vector2();
    private final long[] bytes = new long[7];
    private ActionDefinition follow;

    ParticleChecks(PixscapeEngine engine, ParticleSource shots) {
        this.engine = engine;
        this.shots = shots;
        actions = engine.api().actions();
    }

    void run(float x, float y) {
        destination.set(x, y);
        long before = allocated();
        actions.reserve(32);
        follow = actions.follow(destination);
        long preparation = allocated() - before;
        System.out.println("Particle action reserve and definition bytes " + preparation);
        before = allocated();
        long first = shots.playFollowing(follow);
        long firstLaunch = allocated() - before;
        System.out.println("First playFollowing bytes " + firstLaunch);
        checkFollowing(first, x, y);
        checkTranslation(x, y);
        checkPose(x, y);
        bursts(x, y, true);
        bursts(x, y, false);
    }

    private void checkFollowing(long first, float x, float y) {
        long second = shots.playFollowing(actions.follow(destination).offset(25, 0));
        check(effect(first).getEmitters().first().getX() == x, "first position before publication");
        check(effect(second).getEmitters().first().getX() == x + 25, "independent second position");
        try {
            shots.playFollowing(actions.follow(new Vector2(Float.NaN, y)));
            throw new AssertionError("Invalid initial pose accepted");
        } catch (IllegalStateException expected) {
            check(shots.sync(first) && shots.sync(second), "failed start disturbed another follow");
        }
        frame();
        shots.complete(first);
        destination.set(x + 40, y);
        check(!shots.sync(first) && shots.sync(second), "completion kept the wrong attachment");
        frame();
        check(shots.isActive(first) && effect(first).getEmitters().first().getX() == x, "draining trail moved");
        check(effect(second).getEmitters().first().getX() == x + 65, "second emission stopped");
        long timer = actions.start(shots, second, actions.delay(1));
        shots.cancelFollow(second);
        check(actions.isRunning(timer) && shots.isActive(second) && !shots.sync(second), "cancel affected playback");
        shots.remove(second);
        shots.remove(first);
        frame();
        long next = shots.playFollowing(follow);
        shots.cancelFollow(second);
        check(!shots.sync(second) && shots.sync(next), "stale follow survived reuse");
        shots.remove(next);
        frame();
    }

    private void bursts(float x, float y, boolean shortcut) {
        for (int pass = 0; pass < 66; pass++) {
            measure(x, y, shortcut);
            if (pass < 2 || pass >= 64) {
                String mode = shortcut ? "Following " : "Advanced ";
                System.out.println(mode + "burst " + pass + " (12 shots) start, attach, sync x16, angle, controls, complete, remove "
                        + java.util.Arrays.toString(bytes));
            }
        }
    }

    private ParticleEffect effect(long token) {
        return engine.api().entities().requireEntityId(shots.entityId(token)).particles().prepareEffect();
    }

    private static void check(boolean ok, String message) {
        if (!ok) {
            throw new AssertionError(message);
        }
    }

    private void frame() {
        engine.update(.016f);
        engine.render();
    }

    private void checkTranslation(float x, float y) {
        long shot = shots.play(x, y);
        ParticleEffect effect = effect(shot);
        ParticleEmitter flash = effect.getEmitters().first();
        float base = flash.getAngle().getLowMin();
        shots.directionDeg(shot, 45);
        shots.directionRad(shot, MathUtils.PI / 2);
        check(flash.getAngle().getLowMin() == base + 90, "absolute rotation");
        actions.start(shots, shot, actions.face(new Vector2(x, y)));
        frame();
        check(flash.getAngle().getLowMin() == base + 90, "coincident aim");
        Vector2 target = new Vector2(x, y - 10);
        ActionDefinition aim = actions.face(target);
        actions.start(shots, shot, aim);
        engine.update(.01f);
        check(flash.getAngle().getLowMin() == base - 90, "mobile target below");
        target.set(x + 10, y);
        actions.start(shots, shot, aim);
        engine.update(.01f);
        check(flash.getAngle().getLowMin() == base, "mobile target right");
        ParticleEmitter.Particle live = null;
        for (int i = 0; i < flash.getActiveArray().length; i++) {
            if (flash.getActiveArray()[i]) {
                live = flash.getParticles()[i];
                break;
            }
        }
        check(live != null && !flash.isAttached(), "expected an independent flash");
        float start = live.getX();
        shots.setPosition(shot, x + 20, y);
        effect(shot);
        check(live.getX() == start, "previous birth moved");
        shots.moveWholeEffect(shot, true);
        shots.setPosition(shot, x + 40, y);
        check(live.getX() == start + 20, "whole translation");
        flash.setAttached(true);
        try {
            shots.setPosition(shot, x + 60, y);
            effect(shot);
            check(live.getX() == start + 40, "native attachment moved twice");
            shots.moveWholeEffect(shot, false);
            shots.setPosition(shot, x + 80, y);
            effect(shot);
            check(live.getX() == start + 60, "native attachment lost");
        } finally {
            flash.setAttached(false);
        }
        shots.set(shot, 0, SIZE, 2);
        shots.set(shot, 0, ALPHA, .5f);
        shots.tint(shot, 0, 0x112233FF);
        check(flash.sizeX() == 2 && flash.opacity() == .5f && flash.tint() == 0x112233FF, "emitter controls");
        check(effect.getEmitters().get(1).sizeX() == 1, "other emitter affected");
        shots.remove(shot);
        frame();
        long next = shots.play(x, y);
        ParticleEmitter fresh = effect(next).getEmitters().first();
        check(fresh == flash && fresh.sizeX() == 1 && fresh.opacity() == 1 && fresh.tint() == -1
                && fresh.getAngle().getLowMin() == base, "reset pooled controls");
        shots.directionDeg(shot, 33);
        check(fresh.getAngle().getLowMin() == base, "expired direction");
        shots.remove(next);
        frame();
    }

    private void checkPose(final float x, final float y) {
        final int layer = engine.api().layers().requireIndex("ground effects");
        ActionTarget.Pose pose = new ActionTarget.Pose() {
            public float x() { return x; }
            public float y() { return y; }
            public float scaleX() { return 2; }
            public float scaleY() { return 3; }
            public float originX() { return 1; }
            public float originY() { return 2; }
            public float rotationRad() { return MathUtils.PI / 2; }
            public int layer() { return layer; }
        };
        long shot = shots.play(x, y);
        ParticleEmitter emitter = effect(shot).getEmitters().first();
        float base = emitter.getAngle().getLowMin();
        long tracking = actions.start(shots, shot, actions.follow(pose).imagePoint(2, 2).inherit(true, true));
        check(actions.sync(tracking), "current pose sync");
        Vector2 expected = engine.api().layers().convertPoint(layer, engine.api().layers().requireIndex("air"),
                new Vector2(x, y + 2));
        effect(shot);
        check(emitter.getX() == expected.x && emitter.getY() == expected.y && emitter.sizeX() == 2
                && emitter.sizeY() == 3 && emitter.getAngle().getLowMin() == base + 90, "pose inheritance");
        shots.complete(shot);
        check(!actions.isRunning(tracking), "completion kept attachment");
        shots.remove(shot);
        frame();
    }

    private long allocated() {
        long n = bean.getThreadAllocatedBytes(thread);
        check(n >= 0, "missing allocation counter");
        return n;
    }

    private void measure(float x, float y, boolean shortcut) {
        java.util.Arrays.fill(bytes, 0);
        for (int i = 0; i < burst.length; i++) {
            long t = allocated();
            long shot = burst[i] = shortcut ? shots.playFollowing(follow) : shots.play(x, y);
            long a = allocated();
            long tracking = shortcut ? 0 : actions.start(shots, shot, follow);
            long b = allocated();
            for (int j = 0; j < 16; j++) {
                destination.set(x + j, y + i);
                check(shortcut ? shots.sync(shot) : actions.sync(tracking), "lost attachment");
            }
            long c = allocated();
            if (shortcut) {
                shots.mirroredX(shot, i % 2 == 0);
            } else {
                shots.directionDeg(shot, 15, i % 2 == 0);
            }
            long d = allocated();
            shots.set(shot, SIZE, 1.5f);
            if (shortcut) {
                shots.speed(shot, 1, .5f);
            } else {
                shots.set(shot, SPEED, .5f);
            }
            shots.set(shot, RATE, .75f);
            shots.set(shot, 1, ALPHA, .75f);
            shots.tint(shot, 0xFFEECCFF);
            long e = allocated();
            bytes[0] += a - t;
            bytes[1] += b - a;
            bytes[2] += c - b;
            bytes[3] += d - c;
            bytes[4] += e - d;
        }
        frame();
        for (long shot : burst) {
            long t = allocated();
            shots.complete(shot);
            long a = allocated();
            shots.remove(shot);
            long b = allocated();
            bytes[5] += a - t;
            bytes[6] += b - a;
        }
        frame();
    }
}
