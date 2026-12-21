package games.pixscape.enchantedforest.forest;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Bezier;
import com.badlogic.gdx.math.Interpolation;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.utils.ScreenUtils;
import games.pixscape.runtime.api.ActionDefinition;
import games.pixscape.runtime.api.ActionsAPI;
import games.pixscape.runtime.api.Motion;
import games.pixscape.runtime.engine.PixscapeEngine;

/** Standalone desktop example. Move the pointer, click to fire and press Space to pause. */
public final class ActionExamples extends ApplicationAdapter {
    private final Vector2 goal = new Vector2(510, 275);
    private final Vector2[] orbs = {new Vector2(), new Vector2(), new Vector2()};
    private final Actor shot = new Actor(), butterfly = new Actor(), wisp = new Actor();
    private final Group projectiles = new Group();
    private final boolean verify = Boolean.getBoolean("actions.verify");
    private PixscapeEngine engine;
    private ActionsAPI actions;
    private ActionDefinition launch, flash;
    private ShapeRenderer shapes;
    private boolean paused;
    private int hits, frames;
    private float glow;

    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("Forest lights  |  Move to guide  •  Click to fire  •  Space to pause");
        config.setWindowedMode(960, 540);
        config.setResizable(false);
        config.setOpenGLEmulation(Lwjgl3ApplicationConfiguration.GLEmulation.GL30, 3, 2);
        new Lwjgl3Application(new ActionExamples(), config);
    }

    @Override public void create() {
        OrthographicCamera camera = new OrthographicCamera();
        camera.setToOrtho(false, 960, 540);
        engine = new PixscapeEngine().setWorldCamera(camera);
        engine.loadProject(Gdx.files.internal("."));
        engine.resize(960, 540);
        engine.loadScene(ForestTestSupport.sceneName());
        shapes = new ShapeRenderer();
        shapes.setProjectionMatrix(camera.combined);
        actions = engine.api().actions();
        actions.reserve(24);

        Motion ellipse = actions.orbitAround(goal).radius(120, 50).period(2);
        for (int i = 0; i < orbs.length; i++) {
            actions.start(orbs[i], ellipse.startAngleRad(i * MathUtils.PI2 / 3).forever());
        }
        actions.start(wisp, actions.follow(goal).offset(-80, 60).smoothing(Interpolation.sineOut, .25f));
        Bezier<Vector2> path = new Bezier<>(new Vector2(120, 270), new Vector2(810, 760),
            new Vector2(810, -220), new Vector2(120, 270));
        actions.start(butterfly, actions.followPath(path).speed(300).faceDirection().forever());
        flash = actions.interpolate(1f, 0f, .4f, Interpolation.sine, value -> glow = value);
        launch = actions.sequence(actions.homeTo(goal).speed(600).arrivalRadius(12).faceDirection(),
            actions.run(this::explode), actions.remove());
        fire();
    }

    private void fire() {
        if (shot.getParent() == null) {
            projectiles.addActor(shot);
            shot.setPosition(80, 80);
            actions.start(shot, launch);
        }
    }

    private void explode() {
        hits++;
        actions.start(flash);
    }

    @Override public void render() {
        if (!verify) {
            goal.set(Gdx.input.getX(), 540 - Gdx.input.getY());
            if (Gdx.input.isKeyJustPressed(Input.Keys.SPACE)) {
                paused = !paused;
            }
            if (Gdx.input.justTouched()) {
                fire();
            }
        }
        engine.update(paused ? 0f : verify ? 1f / 60f : Gdx.graphics.getDeltaTime());
        ScreenUtils.clear(.02f, .06f, .09f, 1);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(.33f, .93f, .77f, 1);
        for (Vector2 orb : orbs) {
            shapes.circle(orb.x, orb.y, 6);
        }
        shapes.circle(wisp.getX(), wisp.getY(), 3);
        shapes.setColor(1, .77f, .26f, 1);
        shapes.circle(goal.x, goal.y, 12 + 30 * glow);
        if (shot.getParent() != null) {
            shapes.rect(shot.getX(), shot.getY() - 3, 0, 3, 20, 6, 1, 1, shot.getRotation());
        }
        shapes.setColor(1, .52f, .77f, 1);
        shapes.ellipse(butterfly.getX() - 5, butterfly.getY() - 12, 10, 24, butterfly.getRotation());
        shapes.end();
        if (verify && ++frames == 120) {
            if (hits != 1 || shot.getParent() != null || glow != 0 || !orbs[0].epsilonEquals(630, 275, .001f)) {
                throw new AssertionError("Expected one arrival, removal, completed flash and one revolution");
            }
            System.out.println("ActionExamples passed 120 frames");
            Gdx.app.exit();
        }
    }

    @Override public void dispose() {
        shapes.dispose();
        engine.dispose();
    }
}
