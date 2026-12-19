package games.pixscape.enchantedforest;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ProgressBar;
import com.badlogic.gdx.scenes.scene2d.utils.SpriteDrawable;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.hud.MaterializedHud;

/** Updates the authored screen; the engine retains ownership of its actors and textures. */
final class GameHud {
    private final PixscapeEngine engine;
    private final MageController mage;
    private MaterializedHud bound;
    private Label points, diamonds;
    private ProgressBar life;
    private int shownScore = -1, shownDiamonds = -1, shownHealth = -1;

    GameHud(PixscapeEngine engine, MageController mage) {
        this.engine = engine;
        this.mage = mage;
        update();
    }

    void update() {
        MaterializedHud active = engine.getActiveHud();
        if (active != bound) {
            bound = active;
            points = LootKind.GOLD.label(active);
            diamonds = LootKind.DIAMOND.label(active);
            life = null;
            shownScore = shownDiamonds = shownHealth = -1;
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
        if (points != null && shownScore != mage.score()) {
            shownScore = mage.score();
            points.setText(Integer.toString(shownScore));
        }
        if (diamonds != null && shownDiamonds != mage.diamonds()) {
            shownDiamonds = mage.diamonds();
            diamonds.setText(Integer.toString(shownDiamonds));
        }
        if (shownHealth != mage.health()) {
            shownHealth = mage.health();
            life.setValue(100f * shownHealth / MageController.MAX_HEALTH);
        }
    }
}
