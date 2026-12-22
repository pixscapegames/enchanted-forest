package games.pixscape.enchantedforest.forest.loot;

/** The exported particle effect used by each kind of loot. */
public enum LootKind {
    GOLD("pieces_or_chute150.p"),
    DIAMOND("diamants_chute150.p");

    final String effect;

    LootKind(String effect) {
        this.effect = effect;
    }
}
