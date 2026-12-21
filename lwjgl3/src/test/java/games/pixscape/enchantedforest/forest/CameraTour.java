package games.pixscape.enchantedforest.forest;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.math.Interpolation;
import com.badlogic.gdx.utils.ScreenUtils;
import games.pixscape.enchantedforest.forest.mage.MagePose;
import games.pixscape.enchantedforest.forest.mage.MageTestDriver;
import games.pixscape.runtime.api.ActionsAPI;
import games.pixscape.runtime.api.CameraAPI;
import games.pixscape.runtime.engine.PixscapeEngine;

/** Desktop-only tour. Space replays, S shakes, Escape cancels and resumes tracking. */
public final class CameraTour extends ApplicationAdapter {
    private final boolean verify = Boolean.getBoolean("camera.verify");
    private PixscapeEngine engine;
    private ActionsAPI actions;
    private CameraAPI camera;
    private MagePose mage;
    private long tour;
    private int frame;

    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("Camera tour  |  Space: replay   S: shake   Esc: follow");
        config.setWindowedMode(960, 540);
        config.setResizable(false);
        config.setOpenGLEmulation(Lwjgl3ApplicationConfiguration.GLEmulation.GL30, 3, 2);
        new Lwjgl3Application(new CameraTour(), config);
    }

    @Override public void create() {
        engine = new PixscapeEngine().setWorldCamera(new OrthographicCamera(960, 540));
        engine.loadProject(Gdx.files.internal("."));
        engine.resize(960, 540);
        engine.loadScene(ForestTestSupport.sceneName());
        mage = MageTestDriver.poseOf(engine);
        int ground = engine.api().entities().requireName("Sol").entityId();
        camera = engine.api().camera().follow(mage)
            .boundsFromLayer(engine.api().tiled().requireEntityId(ground).layer());
        actions = engine.api().actions();
        play();
    }

    private void play() {
        tour = actions.start(camera, actions.sequence(
            actions.parallel(
                actions.moveTo(1200f, 800f, 1.5f, Interpolation.sine),
                actions.zoomTo(.7f, 1.5f, Interpolation.sine)),
            actions.delay(.5f),
            actions.zoomTo(1f, .5f, Interpolation.sine)));
    }

    @Override public void render() {
        if (Gdx.input.isKeyJustPressed(Input.Keys.SPACE)) play();
        if (Gdx.input.isKeyJustPressed(Input.Keys.ESCAPE)) actions.cancel(tour);
        if (Gdx.input.isKeyJustPressed(Input.Keys.S) || (verify && frame == 12)) {
            actions.start(camera, actions.shake(18, .5f));
        }
        ScreenUtils.clear(.02f, .05f, .08f, 1);
        engine.update(verify ? .125f : Gdx.graphics.getDeltaTime());
        engine.render();
        if (verify) verifyFrame(++frame);
    }

    private void verifyFrame(int step) {
        if (step >= 12 && step <= 16) {
            if (camera.x() != 1200 || camera.y() != 800 || camera.zoom() != .7f || !actions.isRunning(tour))
                throw new AssertionError("Tour must hold its destination through the delay");
            if (step == 13 && engine.getCamera().position.x == camera.x())
                throw new AssertionError("Expected temporary displacement");
            if (step == 16 && engine.getCamera().position.x != camera.x())
                throw new AssertionError("Shake drifted");
        }
        if (step == 20) {
            if (actions.isRunning(tour) || camera.x() != mage.x() || camera.y() != mage.y() || camera.zoom() != 1)
                throw new AssertionError("Follow must resume on completion");
            System.out.println("CameraTour passed: pan, zoom, hold, shake and follow");
            Gdx.app.exit();
        }
    }

    @Override public void dispose() {
        engine.dispose();
    }
}
