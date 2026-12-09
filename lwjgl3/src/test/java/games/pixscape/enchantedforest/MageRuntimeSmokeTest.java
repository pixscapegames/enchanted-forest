package games.pixscape.enchantedforest;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.utils.ScreenUtils;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.component.spatial.SpatialFootprintComponent;
import games.pixscape.runtime.component.AABBComponent;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.loading.SceneLoadHandle;

import static games.pixscape.enchantedforest.MageLocomotion.*;

/** Real GL/scene/animation integration check; no new test dependency. */
public final class MageRuntimeSmokeTest extends ApplicationAdapter {
    private PixscapeEngine engine;
    private SceneLoadHandle loading;
    private MageController controller;
    private EntityRef mage;
    private OrthographicCamera camera;
    private int assertions;

    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("Enchanted Forest - locomotion integration check");
        config.setWindowedMode(1280, 720);
        config.setOpenGLEmulation(Lwjgl3ApplicationConfiguration.GLEmulation.GL30, 3, 2);
        config.setWindowIcon("libgdx128.png", "libgdx64.png", "libgdx32.png", "libgdx16.png");
        new Lwjgl3Application(new MageRuntimeSmokeTest(), config);
    }

    @Override public void create() {
        camera = new OrthographicCamera(1280, 720);
        camera.update();
        engine = new PixscapeEngine().setWorldCamera(camera);
        engine.loadProject(Gdx.files.internal("."));
        loading = engine.beginLoadScene("main");
    }

    @Override public void render() {
        loading.update();
        if (loading.isFailed()) throw new IllegalStateException("Scene failed", loading.failure());
        if (!loading.isReady()) return;
        try {
            controller = new MageController(engine);
            mage = engine.api().entities().requireName("mage");
            ForestCamera initialCamera = new ForestCamera(engine, camera, controller.transform());
            check(camera.position.x == mage.transform().x() && camera.position.y == mage.transform().y(),
                "camera can follow immediately at scene READY, before the first render");
            step(0, 0);
            expect("mage_idle", false);
            float originX = mage.transform().originX(), scaleX = mage.transform().scaleX();
            SpatialFootprintComponent footprint = engine.getWorld().getMapper(SpatialFootprintComponent.class).get(mage.entityId());
            float radius = footprint.radiusPx, offset = footprint.localOffsetYPx;
            float x = mage.transform().x(), y = mage.transform().y();
            step(LEFT, 0);
            expect("mage_right", true);
            check(mage.transform().x() == x && mage.transform().y() == y, "flip leaves position unchanged");
            step(LEFT, .2f);
            float phase = mage.animation().stateTime();
            step(RIGHT, 0);
            check(mage.animation().stateTime() == phase, "horizontal flip retains phase");

            for (int horizontal : new int[]{RIGHT, LEFT}) {
                for (int vertical : new int[]{UP, DOWN}) {
                    controller = new MageController(engine);
                    step(horizontal, 0);
                    step(0, 0);
                    x = mage.transform().x(); y = mage.transform().y();
                    step(vertical, .01f);
                    expect(vertical == UP ? "mage_rot_up" : "mage_rot_down", horizontal == LEFT);
                    check(mage.transform().x() == x && mage.transform().y() != y, "pivot moves immediately");
                    check(mage.animation().frame() == 0, "forward starts on first authored frame");
                    for (int i = 0; i < 80; i++) step(vertical, 1f / 60);
                    expect(vertical == UP ? "mage_walk_up" : "mage_walk_down", false);
                    step(horizontal, 0);
                    int last = mage.animation().frame();
                    check(last > 0, "reverse starts on last frame");
                    x = mage.transform().x(); y = mage.transform().y();
                    step(horizontal, .2f);
                    check(mage.animation().frame() < last, "reverse progresses backwards");
                    float turnDx = mage.transform().x() - x, turnDy = mage.transform().y() - y;
                    check(turnDx * (horizontal == RIGHT ? 1 : -1) > 0
                        && turnDy * (vertical == UP ? 1 : -1) > 0, "reverse pivot follows a curved diagonal");
                    check(Math.abs(Math.sqrt(turnDx * turnDx + turnDy * turnDy)
                        - MageController.MOVE_SPEED * .2f) < .001, "pivot retains world movement speed");
                    for (int i = 0; i < 80; i++) step(horizontal, 1f / 60);
                    expect("mage_right", horizontal == LEFT);
                    check(mage.animation().isPlaying() && mage.animation().isLooping(), "walk loops after reverse");
                }
            }
            controller = new MageController(engine);
            step(UP, .01f);
            step(0, 0);
            step(0, 2f);
            expect("mage_idle_up", false);
            step(LEFT, .01f);
            step(DOWN, .01f);
            expect("mage_walk_down", false);
            controller.suspend();
            x = mage.transform().x(); y = mage.transform().y();
            step(RIGHT, 1f);
            check(mage.transform().x() == x && mage.transform().y() == y, "suspended keys do not move");
            step(0, 0);
            step(RIGHT | UP, 1f);
            float dx = mage.transform().x() - x, dy = mage.transform().y() - y;
            check(Math.abs(Math.sqrt(dx * dx + dy * dy) - MageController.MOVE_SPEED) < .001, "diagonal world speed");
            check(mage.transform().originX() == originX && mage.transform().scaleX() == scaleX, "origin and scale preserved");
            check(footprint.radiusPx == radius && footprint.localOffsetYPx == offset, "footprint preserved");
            checkForestCamera();
            checkFlyingCreature(initialCamera.bounds);
            System.out.println("Mage real-runtime integration: " + assertions + " assertions passed");
        } finally {
            Gdx.app.exit();
        }
    }

    private void step(int keys, float delta) {
        controller.update(delta, keys);
        ScreenUtils.clear(.035f, .065f, .055f, 1);
        engine.update(delta);
        engine.render();
    }

    private void checkForestCamera() {
        ForestCamera follow = new ForestCamera(engine, camera, controller.transform());
        check(follow.bounds.maxX - follow.bounds.minX > 4000, "loaded background width resolved");
        check(follow.bounds.maxY - follow.bounds.minY > 3000, "loaded background height resolved");
        for (int[] size : new int[][]{{1280, 720}, {2560, 1080}, {720, 1280}, {10000, 200}, {200, 10000}}) {
            camera.viewportWidth = size[0];
            camera.viewportHeight = size[1];
            follow.resize();
            for (int keys : new int[]{LEFT | DOWN, RIGHT | DOWN, RIGHT | UP, LEFT | UP}) {
                controller.update(1000, keys);
                follow.follow();
                check(camera.position.x == mage.transform().x() && camera.position.y == mage.transform().y(),
                    "camera follows bounded mage exactly");
                float halfWidth = camera.viewportWidth * camera.zoom / 2;
                float halfHeight = camera.viewportHeight * camera.zoom / 2;
                check(camera.position.x - halfWidth >= follow.bounds.minX - .001f
                    && camera.position.x + halfWidth <= follow.bounds.maxX + .001f, "view stays inside background horizontally");
                check(camera.position.y - halfHeight >= follow.bounds.minY - .001f
                    && camera.position.y + halfHeight <= follow.bounds.maxY + .001f, "view stays inside background vertically");
            }
        }
        camera.viewportWidth = 1280;
        camera.viewportHeight = 720;
        follow.resize();
        mage.transform().setPosition(follow.bounds.maxX - camera.viewportWidth * camera.zoom / 2,
            (follow.bounds.minY + follow.bounds.maxY) / 2);
        controller = new MageController(engine);
        float y = mage.transform().y();
        controller.update(.25f, RIGHT | DOWN);
        follow.follow();
        check(mage.transform().x() == follow.bounds.maxX - camera.viewportWidth * camera.zoom / 2 && mage.transform().y() < y,
            "movement slides along edge instead of blocking both axes");
        engine.update(0);
        engine.render();
    }

    private void checkFlyingCreature(ForestBounds background) {
        FlyingCreatureController[] flying = FlyingCreatureController.createAll(engine, background, 42);
        check(flying.length == 4, "four independent controllers created");
        EntityRef[] creatures = new EntityRef[4];
        AABBComponent[] boxes = new AABBComponent[4];
        float[] scales = new float[4], previousX = new float[4], previousY = new float[4], previousTime = new float[4];
        float[] previousHeading = new float[4], previousTilt = new float[4];
        boolean[] hovering = new boolean[4], sawLeft = new boolean[4], sawRight = new boolean[4], sawHover = new boolean[4];
        boolean independentPauses = false;
        for (int n = 0; n < 4; n++) {
            creatures[n] = engine.api().entities().requireName("flying_creature_" + (n + 1));
            boxes[n] = engine.api().ecs().mapper(AABBComponent.class).get(creatures[n].entityId());
            scales[n] = creatures[n].transform().scaleX();
        }
        for (int i = 0; i < 240; i++) {
            for (int n = 0; n < 4; n++) {
                hovering[n] = flying[n].flight.hovering && flying[n].flight.hoverRemaining > .25f;
                previousTime[n] = creatures[n].animation().stateTime();
                previousX[n] = creatures[n].transform().x();
                previousY[n] = creatures[n].transform().y();
                previousHeading[n] = flying[n].flight.headingRad;
                previousTilt[n] = creatures[n].transform().rotationRad();
                flying[n].update(.25f);
            }
            engine.update(.25f);
            engine.render();
            for (int n = 0; n < 4; n++) {
                EntityRef creature = creatures[n];
                AABBComponent box = boxes[n];
                check(creature.sprite().flipX() == flying[n].flight.flip, "creature sprite uses its own flight flip");
                check(Math.abs(creature.transform().rotationRad()) <= CreatureFlight.MAX_TILT, "creature tilt capped");
                double headingChange = flying[n].flight.headingRad - previousHeading[n];
                check(Math.abs(Math.atan2(Math.sin(headingChange), Math.cos(headingChange)))
                    <= CreatureFlight.TURN_RATE * .25f + .001f, "runtime heading turns gradually");
                check(Math.abs(creature.transform().rotationRad() - previousTilt[n])
                    <= CreatureFlight.TILT_RATE * .25f + .001f, "runtime sprite inclination turns gradually");
                check(creature.transform().scaleX() == scales[n], "each authored scale preserved");
                check(box.minX >= background.minX - .01f && box.maxX <= background.maxX + .01f
                    && box.minY >= background.minY - .01f && box.maxY <= background.maxY + .01f,
                    "entire rotated creature stays inside background");
                check(creature.animation().isPlaying() && creature.animation().isLooping(), "wings keep looping");
                if (hovering[n]) {
                    check(creature.transform().x() == previousX[n] && creature.transform().y() == previousY[n],
                        "runtime hovering is stationary");
                    check(creature.animation().stateTime() > previousTime[n], "wing playback continues during hover");
                    sawHover[n] = true;
                }
                sawLeft[n] |= creature.sprite().flipX();
                sawRight[n] |= !creature.sprite().flipX();
                independentPauses |= flying[n].flight.hovering != flying[0].flight.hovering;
                if (i == 0) {
                    for (int other = 0; other < n; other++) {
                        float dx = creature.transform().x() - previousX[n];
                        float dy = creature.transform().y() - previousY[n];
                        float otherDx = creatures[other].transform().x() - previousX[other];
                        float otherDy = creatures[other].transform().y() - previousY[other];
                        check(Math.abs(dx - otherDx) + Math.abs(dy - otherDy) > .01f,
                            "each pair starts with a different travel vector, not just a different position");
                    }
                }
            }
        }
        for (int n = 0; n < 4; n++) {
            check(sawLeft[n] && sawRight[n] && sawHover[n], "each creature flies both ways and hovers independently");
        }
        check(independentPauses, "hover timers are not synchronized");
    }

    private void expect(String name, boolean flip) {
        check(mage.sprite().assetId() == engine.getAnimationRegistry().getByName(name).assetId(), name);
        check(mage.sprite().flipX() == flip, name + " flip");
    }

    private void check(boolean value, String message) {
        assertions++;
        if (!value) throw new AssertionError(message);
    }

    @Override public void dispose() { if (engine != null) engine.dispose(); }
}
