package games.pixscape.enchantedforest;

/** One playthrough. Only earned rewards survive a change of World. */
final class GameProgress {
    int gold;
    int diamonds;
    boolean elfGiftGiven;

    void collectGold(int amount) { gold += amount; }
    void collectDiamonds(int amount) { diamonds += amount; }
}
