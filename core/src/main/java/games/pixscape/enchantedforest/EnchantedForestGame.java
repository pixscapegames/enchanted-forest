package games.pixscape.enchantedforest;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.utils.GdxRuntimeException;
import com.badlogic.gdx.utils.ScreenUtils;
import games.pixscape.enchantedforest.forest.ForestScene;
import games.pixscape.enchantedforest.forest.mage.MageEffects;
import games.pixscape.enchantedforest.scene.GameProgress;
import games.pixscape.enchantedforest.scene.GameScene;
import games.pixscape.enchantedforest.scene.SceneDirector;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.loading.SceneLoadHandle;

/** Application lifetime shared by the desktop, browser and Android launchers. */
public class EnchantedForestGame extends ApplicationAdapter implements SceneDirector.Host {
    final SceneDirector scenes = new SceneDirector(this);
    private final GameProgress progress = new GameProgress();
    PixscapeEngine engine;
    private boolean paused;
    private boolean inputFocused = true;
    private Throwable reportedFailure;
    private SpriteBatch errorBatch;
    private BitmapFont errorFont;

    @Override public void create() {
        if (Gdx.gl30 == null) throw new GdxRuntimeException("Pixscape requires GL30 / WebGL2.");
        engine = new PixscapeEngine();
        configureReserves(engine);
        engine.loadProject(projectRoot());
        resize(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        requestForest();
        Gdx.app.log("EnchantedForest", "GL: " + Gdx.gl.glGetString(com.badlogic.gdx.graphics.GL20.GL_VERSION));
    }

    FileHandle projectRoot() {
        return Gdx.files.internal(PixscapeEngine.RUNTIME_DIR_NAME + "/project.json").parent().parent();
    }

    static void configureReserves(PixscapeEngine engine) {
        // Engine-wide. A stopped trail can still fade while the next dash starts.
        MageEffects.reserveTrails(engine);
        engine.setVfxReserve(4096);
    }

    void requestForest() {
        ForestScene forest = new ForestScene(engine, progress);
        if (!scenes.request(forest)) {
            throw new GdxRuntimeException("Missing initial scene " + forest.name());
        }
    }

    @Override public void render() {
        ScreenUtils.clear(0.035f, 0.065f, 0.055f, 1f);
        boolean playing = !paused && inputFocused;
        scenes.frame(Gdx.graphics.getDeltaTime(), playing);
        Throwable failure = scenes.failure();
        if (failure != null) showLoadError(failure, playing);
    }

    @Override public boolean hasScene(String name) {
        return engine.hasScene(name);
    }

    @Override public SceneLoadHandle begin(GameScene next, int width, int height) {
        reportedFailure = null;
        // These settings survive World replacement. Start every visit with its own view and hooks.
        engine.setWorldCamera(new OrthographicCamera());
        if (width > 0) engine.resize(width, height);
        engine.setPreRenderSystemCustomizer(null);
        engine.setPostRenderSystemCustomizer(null);
        next.beforeLoad();
        return engine.beginLoadScene(next.name());
    }

    @Override public void present(float seconds) {
        engine.update(seconds);
        engine.render();
    }

    private void showLoadError(Throwable failure, boolean playing) {
        if (reportedFailure != failure) {
            reportedFailure = failure;
            Gdx.app.error("EnchantedForest", "Scene load failed", failure);
        }
        if (errorBatch == null) {
            errorBatch = new SpriteBatch();
            errorFont = new BitmapFont();
            errorFont.getCache().setText("Scene load failed.\nPress R or tap to return to the forest.", 16, 56);
        }
        errorBatch.begin();
        errorFont.getCache().draw(errorBatch);
        errorBatch.end();
        if (playing && (Gdx.input.isKeyJustPressed(Input.Keys.R) || Gdx.input.justTouched())) {
            requestForest();
        }
    }

    @Override public void resize(int width, int height) {
        if (engine == null || width <= 0 || height <= 0) return;
        engine.resize(width, height);
        scenes.resize(width, height);
    }

    /** Desktop and browser focus changes leave the UI input processor in place. */
    public void setInputFocused(boolean focused) {
        inputFocused = focused;
        if (!focused) scenes.suspend();
    }

    @Override public void pause() {
        paused = true;
        scenes.suspend();
    }

    @Override public void resume() { paused = false; }

    @Override public void dispose() {
        if (engine == null) return;
        try {
            scenes.close();
        } finally {
            if (errorFont != null) errorFont.dispose();
            if (errorBatch != null) errorBatch.dispose();
            engine.dispose();
            engine = null;
        }
    }
}
