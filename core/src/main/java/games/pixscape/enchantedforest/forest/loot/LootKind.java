package games.pixscape.enchantedforest.forest.loot;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import games.pixscape.runtime.hud.MaterializedHud;

/** A pile keeps the same exported effect and counter for its entire lifetime. */
public enum LootKind {
    GOLD("pieces_or_chute150.p", "label-1"),
    DIAMOND("diamants_chute150.p", "label-2");

    final String effect;
    private final String labelId;

    LootKind(String effect, String labelId) {
        this.effect = effect;
        this.labelId = labelId;
    }

    public Label label(MaterializedHud hud) {
        Actor actor = hud == null ? null : hud.actor(labelId);
        return actor instanceof Label ? (Label) actor : null;
    }
}
