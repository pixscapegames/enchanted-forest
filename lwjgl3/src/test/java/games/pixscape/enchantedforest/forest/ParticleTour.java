package games.pixscape.enchantedforest.forest;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.math.Bezier;
import com.badlogic.gdx.math.Interpolation;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.ScreenUtils;
import games.pixscape.runtime.api.ActionDefinition;
import games.pixscape.runtime.api.ActionsAPI;
import games.pixscape.runtime.api.ParticleSource;
import games.pixscape.runtime.engine.PixscapeEngine;

import static games.pixscape.runtime.api.ParticleSource.Parameter.*;

/** Run from assets. Click to launch, move to guide, hold Space to change the curved shot. */
public final class ParticleTour extends ApplicationAdapter {
    private static final String SPELL = "sort_mage_electrique.p";
    private final boolean verify = Boolean.getBoolean("particles.verify");
    private final Vector2 goal = new Vector2();
    private PixscapeEngine engine;
    private ActionsAPI actions;
    private ParticleSource shots;
    private ActionDefinition seek, bend;
    private long guided, curved;
    private float x, y;
    private int frame;

    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("Electric trails  |  Click to fire   Move to guide   Space to intensify");
        config.setWindowedMode(960, 540);
        config.setResizable(false);
        config.setOpenGLEmulation(Lwjgl3ApplicationConfiguration.GLEmulation.GL30, 3, 2);
        new Lwjgl3Application(new ParticleTour(), config);
    }

    @Override public void create() {
        OrthographicCamera camera = new OrthographicCamera();
        camera.setToOrtho(false, 960, 540);
        engine = new PixscapeEngine().setWorldCamera(camera);
        engine.loadProject(Gdx.files.internal("."));
        engine.prepareParticlePool(SPELL, 12);
        engine.resize(960, 540);
        engine.loadScene(ForestTestSupport.sceneName());
        actions = engine.api().actions();
        shots = engine.api().particles().createSource(SPELL).layer("air").loop(true);
        x = camera.position.x;
        y = camera.position.y;
        if (verify) {
            new ParticleChecks(engine, shots).run(x, y);
        }
        Bezier<Vector2> curve = new Bezier<>(new Vector2(x - 350, y - 100),
                new Vector2(x, y + 450), new Vector2(x + 350, y - 100));
        seek = actions.homeTo(goal).speed(600).faceDirection();
        bend = actions.followPath(curve).duration(1.5f, Interpolation.sine).faceDirection();
        launch();
    }

    private void launch() {
        shots.remove(guided);
        shots.remove(curved);
        guided = shots.play(x - 350, y);
        curved = shots.play(x - 350, y - 100);
        actions.start(shots, guided, actions.sequence(seek, actions.run(() -> shots.complete(guided))));
        actions.start(shots, curved, actions.sequence(bend, actions.run(() -> shots.complete(curved))));
    }

    @Override public void render() {
        if (!verify && Gdx.input.justTouched()) {
            launch();
        }
        if (verify) {
            goal.set(x + 330, y + Math.min(frame, 60));
        } else {
            engine.api().coordinates().screenToWorld(engine.api().layers().requireIndex("air"),
                    Gdx.input.getX(), Gdx.graphics.getHeight() - Gdx.input.getY(), goal);
        }
        boolean boost = verify ? frame < 45 : Gdx.input.isKeyPressed(Input.Keys.SPACE);
        shots.set(curved, SIZE, boost ? 1.6f : 1);
        shots.set(curved, SPEED, boost ? .35f : .8f);
        shots.set(curved, RATE, boost ? 2 : 1);
        shots.set(curved, ALPHA, boost ? 1 : .65f);
        shots.tint(curved, boost ? 0xFF80FFFF : 0x80FFFFFF);
        ScreenUtils.clear(.02f, .05f, .08f, 1);
        engine.update(verify ? 1f / 60 : Gdx.graphics.getDeltaTime());
        engine.render();
        if (verify && ++frame == 240) {
            if (shots.isActive(guided) || shots.isActive(curved)) {
                throw new AssertionError("The two guided effects must expire");
            }
            System.out.println("ParticleTour passed");
            Gdx.app.exit();
        }
    }

    @Override public void dispose() {
        engine.dispose();
    }
}
