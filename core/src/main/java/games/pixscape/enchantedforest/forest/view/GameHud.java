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
        update();
    }

    public void update() {
        MaterializedHud active = engine.getActiveHud();
        if (active != bound) {
            bound = active;
            gold = LootKind.GOLD.label(active);
            diamonds = LootKind.DIAMOND.label(active);
            life = null;
            shownHealth = -1;
            if (active != null) {
                life = active.progressBar("progress-bar-1");
                // The exported built-in style uses a tinted white SpriteDrawable. Copy both
                // style and fill, leaving the shared skin and other widgets untouched.
                ProgressBar.ProgressBarStyle style = new ProgressBar.ProgressBarStyle(life.getStyle());
                style.knobBefore = ((SpriteDrawable) style.knobBefore).tint(new Color(.9f, .12f, .12f, 1));
                style.disabledKnobBefore = style.knobBefore;
                life.setStyle(style);
                life.setRange(0, 100);
                life.setStepSize(1);
                life.setAnimateDuration(0);
            }
        }
        if (bound == null) return;
        // Label keeps its last integer and writes changed digits into its own buffer.
        if (gold != null) gold.setText(progress.gold());
        if (diamonds != null) diamonds.setText(progress.diamonds());
        if (shownHealth != mage.health()) {
            shownHealth = mage.health();
            life.setValue(100f * shownHealth / MageController.maxHealth());
        }
    }
}
