package games.pixscape.enchantedforest.forest.view;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ProgressBar;
import com.badlogic.gdx.scenes.scene2d.utils.SpriteDrawable;
import games.pixscape.enchantedforest.forest.loot.LootKind;
import games.pixscape.enchantedforest.forest.mage.MageController;
import games.pixscape.enchantedforest.scene.GameProgress;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.hud.MaterializedHud;

/** Updates the authored screen; the engine retains ownership of its actors and textures. */
public final class GameHud {
    private static final String SCREEN = "hud/game";
    private static final String CONTEXT = "Murmures requires HUD " + SCREEN;

    private final PixscapeEngine engine;
    private final MageController mage;
    private final GameProgress progress;
    private MaterializedHud bound;
    private Label gold, diamonds;
    private ProgressBar life;
    private int shownHealth = -1;

    public GameHud(PixscapeEngine engine, MageController mage, GameProgress progress) {
        this.engine = engine;
        this.mage = mage;
        this.progress = progress;
        MaterializedHud active = engine.getActiveHud();
        if (active == null || !SCREEN.equals(engine.getActiveSceneMeta().defaultHudScreenId)) {
            throw new IllegalStateException(CONTEXT + " at READY");
        }
        bind(active);
        refreshValues();
    }

    public void update() {
        MaterializedHud active = engine.getActiveHud();
        if (active != bound) bind(active);
        if (bound != null) refreshValues();
    }

    /** Borrow the current destination even if a replacement occurred since the last update. */
    public Label attachedCounter(LootKind kind) {
        if (engine.getActiveHud() != bound) update();
        Label label = kind == LootKind.GOLD ? gold : diamonds;
        return label != null && label.getStage() != null ? label : null;
    }

    private void refreshValues() {
        gold.setText(progress.gold());
        diamonds.setText(progress.diamonds());
        if (shownHealth != mage.health()) {
            shownHealth = mage.health();
            life.setValue(100f * shownHealth / MageController.maxHealth());
        }
    }

    private void bind(MaterializedHud active) {
        // Drop all references before resolving a replacement. A deliberate hide suspends flights.
        bound = null;
        gold = diamonds = null;
        life = null;
        shownHealth = -1;
        if (active == null) return;

        Label coins, gems;
        ProgressBar health;
        try {
            coins = active.label("label-1");
            gems = active.label("label-2");
            health = active.progressBar("progress-bar-1");
        } catch (IllegalArgumentException invalid) {
            throw new IllegalStateException(CONTEXT + ": " + invalid.getMessage(), invalid);
        }
        configureHealth(health);
        gold = coins;
        diamonds = gems;
        life = health;
        bound = active;
    }

    private static void configureHealth(ProgressBar life) {
        // Tint only our own style copy. A different authored drawable is also valid.
        if (life.getStyle().knobBefore instanceof SpriteDrawable fill) {
            ProgressBar.ProgressBarStyle style = new ProgressBar.ProgressBarStyle(life.getStyle());
            style.knobBefore = fill.tint(new Color(.9f, .12f, .12f, 1));
            style.disabledKnobBefore = style.knobBefore;
            life.setStyle(style);
        }
        life.setRange(0, 100);
        life.setStepSize(1);
        life.setAnimateDuration(0);
    }
}
