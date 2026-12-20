package games.pixscape.enchantedforest;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.ScreenUtils;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.api.TiledLayerFacade;
import games.pixscape.runtime.component.spatial.SpatialFootprintComponent;
import games.pixscape.runtime.component.AABBComponent;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.loading.SceneLoadHandle;

import static games.pixscape.enchantedforest.CreatureFlight.Phase.HOVER;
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
        loading = engine.beginLoadScene(ForestScene.NAME);
    }

    @Override public void render() {
        loading.update();
        if (loading.isFailed()) throw new IllegalStateException("Scene failed", loading.failure());
        if (!loading.isReady()) return;
        try {
            controller = new MageController(engine);
            mage = engine.api().entities().requireName("mage");
            ForestCamera initialCamera = new ForestCamera(ForestBounds.fromGround(engine), camera, controller.transform());
            check(camera.position.x == controller.transform().x() && camera.position.y == controller.transform().y(),
                "camera can follow immediately at scene READY, before the first render");
            step(0, 0);
            expect("mage_idle", false);
            float originX = controller.transform().originX(), scaleX = controller.transform().scaleX();
            SpatialFootprintComponent footprint = engine.getWorld().getMapper(SpatialFootprintComponent.class).get(mage.entityId());
            float radius = footprint.radiusPx, offset = footprint.localOffsetYPx;
            float x = controller.transform().x(), y = controller.transform().y();
            step(LEFT, 0);
            expect("mage_right", true);
            check(controller.transform().x() == x && controller.transform().y() == y, "flip leaves position unchanged");
            EntityRef root = mage.parent();
            float localX = mage.transform().x(), localY = mage.transform().y();
            float rootX = root.transform().x();
            step(LEFT, .2f);
            check(root.transform().x() < rootX && mage.transform().x() == localX && mage.transform().y() == localY,
                "movement translates the Game Object and preserves the animated member offset");
            Vector2 position = mage.transform().localToWorld(0, 0, new Vector2());
            check(position.epsilonEquals(controller.transform().x(), controller.transform().y(), .001f),
                "gameplay tracks the resolved world position of the sprite");
            float phase = mage.animation().stateTime();
            step(RIGHT, 0);
            check(mage.animation().stateTime() == phase, "horizontal flip retains phase");

            for (int horizontal : new int[]{RIGHT, LEFT}) {
                for (int vertical : new int[]{UP, DOWN}) {
                    controller = new MageController(engine);
                    step(horizontal, 0);
                    step(0, 0);
                    x = controller.transform().x(); y = controller.transform().y();
                    step(vertical, .01f);
                    expect(vertical == UP ? "mage_rot_up" : "mage_rot_down", horizontal == LEFT);
                    check(controller.transform().x() == x && controller.transform().y() != y, "pivot moves immediately");
                    check(mage.animation().frame() == 0, "forward starts on first authored frame");
                    for (int i = 0; i < 80; i++) step(vertical, 1f / 60);
                    expect(vertical == UP ? "mage_walk_up" : "mage_walk_down", false);
                    step(horizontal, 0);
                    int last = mage.animation().frame();
                    check(last > 0, "reverse starts on last frame");
                    x = controller.transform().x(); y = controller.transform().y();
                    step(horizontal, .2f);
                    check(mage.animation().frame() < last, "reverse progresses backwards");
                    float turnDx = controller.transform().x() - x, turnDy = controller.transform().y() - y;
                    check(turnDx * (horizontal == RIGHT ? 1 : -1) > 0
                        && turnDy * (vertical == UP ? 1 : -1) > 0, "reverse pivot follows a curved diagonal");
                    // The speed determines the length of the arc, not its chord.
                    String pivotClip = vertical == UP ? "mage_rot_up" : "mage_rot_down";
                    double duration = engine.api().animations().definition(pivotClip).defaultClipInfo().duration()
                        / AnimationSpeed.MAGE;
                    double omega = Math.PI / (2 * duration);
                    double turnRadius = MageController.MOVE_SPEED / omega;
                    check(Math.abs(Math.abs(turnDx) - turnRadius * (1 - Math.cos(.2 * omega))) < .001,
                        "horizontal displacement follows the circular arc");
                    check(Math.abs(Math.abs(turnDy) - turnRadius * Math.sin(.2 * omega)) < .001,
                        "vertical displacement follows the circular arc");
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
            x = controller.transform().x(); y = controller.transform().y();
            step(RIGHT, 1f);
            check(controller.transform().x() == x && controller.transform().y() == y, "suspended keys do not move");
            step(0, 0);
            step(RIGHT | UP, 1f);
            float dx = controller.transform().x() - x, dy = controller.transform().y() - y;
            check(Math.abs(Math.sqrt(dx * dx + dy * dy) - MageController.MOVE_SPEED) < .001, "diagonal world speed");
            check(controller.transform().originX() == originX && controller.transform().scaleX() == scaleX, "origin and scale preserved");
            check(footprint.radiusPx == radius && footprint.localOffsetYPx == offset, "footprint preserved");
            checkForestCamera(initialCamera);
            checkFlyingCreature(initialCamera.bounds);
            checkInheritedContact();
            System.out.println("Mage real-runtime integration: " + assertions + " assertions passed");
        } finally {
            Gdx.app.exit();
        }
    }

    private void checkInheritedContact() {
        EntityRef root = mage.parent();
        root.transform().setPosition(120, 260).setRotationRad(.4f);
        mage.transform().setPosition(33, 54).setRotationRad(-.7f);
        engine.update(0);
        engine.render();
        Vector2 foot = new Vector2(6, -21).rotateRad(.4f);
        Vector2 target = new Vector2(root.transform().x(), root.transform().y()).add(foot);
        Vector2 member = mage.transform().localToWorld(0, 0, new Vector2());
        Vector2 local = new Vector2(target).sub(member).rotateRad(.3f);
        mage.spatial().setFootprint(local.x, local.y, 17);
        ForestBounds terrain = ForestBounds.fromGround(engine);
        MagePose own = new MagePose(mage, terrain);
        System.out.println("Member origin=" + member + " local=" + local + " target=" + target
            + " contact=(" + own.groundX() + "," + own.groundY() + ") angle=" + own.rotationRad());
        check(Math.abs(own.groundX() - target.x) < .001f && Math.abs(own.groundY() - target.y) < .001f,
            "equivalent rotated member footprint");
        mage.spatial().removeFootprint();
        try {
            new MagePose(mage, terrain);
            throw new AssertionError("Missing contact accepted");
        } catch (IllegalStateException expected) {
            check(expected.getMessage().contains("footprint"), "missing footprint diagnostic");
        }
        root.spatial().setFootprint(6, -21, 17);
        MagePose pose = new MagePose(mage, terrain);
        check(Math.abs(own.groundX() - pose.groundX()) < .001f && Math.abs(own.groundY() - pose.groundY()) < .001f,
            "switching owner preserves the same ground point");
        check(!mage.spatial().hasOwnFootprint() && pose.footRadius == 17, "inherited radius");
        checkGround(pose, root, foot);
        pose.moveBy(17, -13);
        checkGround(pose, root, foot);
        engine.update(0);
        engine.render();
        checkGround(pose, root, foot);
        pose.setPosition(405, 308);
        check(Math.abs(pose.x() - 405) < .001f && Math.abs(pose.y() - 308) < .001f, "visual position");
        checkGround(pose, root, foot);
        engine.update(0);
        engine.render();
        checkGround(pose, root, foot);
        pose.moveBy(-1000, -1000);
        near(pose.groundX(), terrain.minX + pose.footRadius, "inherited left limit");
        near(pose.groundY(), terrain.minY + pose.footRadius, "inherited bottom limit");
    }

    private void checkGround(MagePose pose, EntityRef root, Vector2 foot) {
        check(Math.abs(pose.groundX() - root.transform().x() - foot.x) < .001f
            && Math.abs(pose.groundY() - root.transform().y() - foot.y) < .001f, "contact uses the owner frame");
    }

    private void step(int keys, float delta) {
        controller.update(delta, keys);
        ScreenUtils.clear(.035f, .065f, .055f, 1);
        engine.update(delta);
        engine.render();
    }

    private void checkForestCamera(ForestCamera follow) {
        int ground = engine.api().entities().requireName("Sol").entityId();
        TiledLayerFacade layer = engine.api().tiled().requireEntityId(ground).layer();
        float startX = layer.tileToWorldX(0, 0);
        float startY = layer.tileToWorldY(0, 0);
        float endX = startX + layer.width() * layer.tileWidth();
        float endY = startY + layer.height() * layer.tileHeight();
        float midX = (startX + endX) / 2, midY = (startY + endY) / 2;
        MagePose pose = controller.transform();
        for (int[] size : new int[][]{{1280, 720}, {2560, 1080}, {720, 1280}, {10000, 200}, {200, 10000}}) {
            camera.viewportWidth = size[0];
            camera.viewportHeight = size[1];
            pose.setPosition(midX, midY);
            follow.resize();
            check(pose.x() == midX && pose.y() == midY && camera.position.x == midX && camera.position.y == midY,
                "resize at center");
            float hw = camera.viewportWidth * camera.zoom / 2;
            float hh = camera.viewportHeight * camera.zoom / 2;
            for (int keys : new int[]{LEFT, RIGHT, UP, DOWN, LEFT | DOWN, RIGHT | DOWN, RIGHT | UP, LEFT | UP}) {
                controller.update(0, 0);
                pose.setPosition(midX, midY);
                controller.update(1000, keys);
                float x = pose.x(), y = pose.y();
                float fx = pose.groundX(), fy = pose.groundY(), r = pose.footRadius;
                check(fx >= startX + r && fx <= endX - r && fy >= startY + r && fy <= endY - r,
                    "entire footprint inside Sol before follow");
                if ((keys & LEFT) != 0) near(fx, startX + r, "left foot limit");
                if ((keys & RIGHT) != 0) near(fx, endX - r, "right foot limit");
                if ((keys & UP) != 0) near(fy, endY - r, "upper foot limit");
                if ((keys & DOWN) != 0) near(fy, startY + r, "lower foot limit");
                follow.follow();
                check(pose.x() == x && pose.y() == y, "follow cannot move the mage");
                near(camera.position.x, Math.max(startX + hw, Math.min(endX - hw, x)), "camera X");
                near(camera.position.y, Math.max(startY + hh, Math.min(endY - hh, y)), "camera Y");
                for (int i : new int[]{-1, 1}) for (int j : new int[]{-1, 1}) {
                    float tileX = (camera.position.x + i * hw - startX) / layer.tileWidth();
                    float tileY = (camera.position.y + j * hh - startY) / layer.tileHeight();
                    check(tileX >= -.0001f && tileX <= layer.width() + .0001f
                        && tileY >= -.0001f && tileY <= layer.height() + .0001f, "corner inside loaded tile grid");
                }
                if (size[0] == 1280) checkRenderedCorners();
            }
        }

        // The last walk ended at the upper left corner.
        float x = pose.x(), y = pose.y();
        camera.viewportWidth = 1280;
        camera.viewportHeight = 720;
        follow.resize();
        check(pose.x() == x && pose.y() == y, "resize in a corner leaves the mage alone");
        for (float zoom : new float[]{.65f, 2, 8, 12, 1}) {
            camera.zoom = zoom;
            follow.follow();
            check(pose.x() == x && pose.y() == y, "zoom cannot move the mage");
            near(camera.position.x, Math.min(midX, startX + 640 * zoom), "left or centered");
            near(camera.position.y, Math.max(midY, endY - 360 * zoom), "top or centered");
        }
        camera.viewportWidth = 960;
        follow.follow();
        near(camera.position.x, startX + 480, "viewport change without resize callback");
        camera.viewportWidth = 1280;
        follow.resize();
        for (int fps : new int[]{30, 60, 120, 144}) checkEdgeMotion(follow, midY, fps);
        checkRenderedCorners();
    }

    private void checkEdgeMotion(ForestCamera follow, float y, int fps) {
        MagePose pose = controller.transform();
        float dt = 1f / fps;
        float right = follow.bounds.maxX - camera.viewportWidth * camera.zoom / 2;
        controller.update(0, 0);
        pose.setPosition(right - 2, y);
        controller.update(dt, RIGHT);
        follow.follow();
        near(camera.position.x, right, "camera stops at its limit");
        check(pose.x() > camera.position.x, "mage continues past the camera limit");

        pose.setPosition(follow.bounds.maxX, y);
        float edge = pose.x();
        for (int i = 0; i < fps; i++) {
            controller.update(dt, RIGHT);
            follow.follow();
            check(pose.x() == edge && pose.y() == y && camera.position.y == y, "no drift under pressure");
        }
        for (int i = 0; i < fps; i++) {
            controller.update(dt, UP);
            follow.follow();
            check(pose.x() == edge && pose.y() == camera.position.y, "pivot and walk slide along the edge");
        }
        // EF3c.2 integrates the quarter turn, then travels straight for the residual time.
        float travel = pose.y() - y;
        check(Math.abs(travel - (320 + 320 / Math.PI)) < .04, "vertical travel at " + fps + " FPS");
        System.out.println("Edge pivot " + fps + " FPS: " + travel);
        controller.update(0, 0);
        controller.update(.1f, RIGHT | UP);
        check(pose.x() == edge && pose.y() > y + travel, "diagonal retains its free component");
        float before = pose.y();
        controller.update(.1f, RIGHT | DOWN, MageActions.ROTATION);
        follow.follow();
        controller.syncEffects();
        check(pose.x() == edge && pose.y() < before && controller.effects().hasVortex(), "rotation slides");
        check(controller.receiveHit(1, 1), "hit near edge");
        before = pose.y();
        controller.update(1, 0);
        check(pose.x() == edge && pose.y() > before, "recoil slides");
        controller.update(0, 0); // Release the action lock after hurt.
        before = pose.y();
        controller.update(.1f, LEFT, MageActions.STAFF);
        engine.update(.1f);
        engine.render();
        expect("mage_baton", !engine.api().animations().definition("mage_baton").defaultClipInfo().flipX());
        check(pose.x() == edge && pose.y() == before, "staff pose preserves footprint");
        controller.update(1, 0);
        controller.update(0, 0);
        follow.follow();
        for (int i = 0; i < fps * 2; i++) {
            float previous = camera.position.x;
            controller.update(dt, LEFT);
            follow.follow();
            near(camera.position.x, Math.min(right, pose.x()), "continuous return to center");
            check(camera.position.x <= previous && previous - camera.position.x <= MageController.MOVE_SPEED * dt + .001f,
                "no jump when tracking resumes");
        }
        check(camera.position.x == pose.x() && pose.x() < right, "tracking resumed");
    }

    private void near(float actual, float expected, String message) {
        check(Math.abs(actual - expected) < .002f, message + " expected " + expected + " got " + actual);
    }

    private void checkRenderedCorners() {
        ScreenUtils.clear(1, 0, 1, 1);
        engine.update(0);
        engine.render();
        int w = Gdx.graphics.getBackBufferWidth(), h = Gdx.graphics.getBackBufferHeight();
        Pixmap pixels = Pixmap.createFromFrameBuffer(0, 0, w, h);
        try {
            for (int x : new int[]{0, w - 1}) for (int y : new int[]{0, h - 1}) {
                check((pixels.getPixel(x, y) >>> 8) != 0xff00ff, "rendered ground covers corner " + x + ", " + y);
            }
        } finally {
            pixels.dispose();
        }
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
                hovering[n] = flying[n].flight.phase == HOVER && flying[n].flight.phaseRemaining > .25f;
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
                    <= FlightPath.TURN_RATE * .25f + .001f, "runtime heading turns gradually");
                check(Math.abs(creature.transform().rotationRad() - previousTilt[n])
                    <= CreatureFlight.TILT_RATE * .25f + .001f, "runtime sprite inclination turns gradually");
                check(creature.transform().scaleX() == scales[n], "each authored scale preserved");
                check(background.contains(box.minX, box.minY) && background.contains(box.maxX, box.maxY)
                    && background.contains(box.minX, box.maxY) && background.contains(box.maxX, box.minY),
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
                independentPauses |= (flying[n].flight.phase == HOVER) != (flying[0].flight.phase == HOVER);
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
        check(mage.sprite().assetId() == engine.api().animations().definition(name).assetId(), name);
        check(mage.sprite().flipX() == flip, name + " flip");
    }

    private void check(boolean value, String message) {
        assertions++;
        if (!value) throw new AssertionError(message);
    }

    @Override public void dispose() { if (engine != null) engine.dispose(); }
}
