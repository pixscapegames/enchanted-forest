package games.pixscape.enchantedforest.scene;

/** Values that survive a World replacement. Only arrivals count towards the balance. */
public final class GameProgress {
    private int gold, diamonds;
    private boolean elfGiftGiven;

    public int gold() { return gold; }
    public int diamonds() { return diamonds; }
    public boolean elfGiftGiven() { return elfGiftGiven; }

    public void markElfGiftGiven() { elfGiftGiven = true; }
    public void collectGold() { gold++; }
    public void collectDiamond() { diamonds++; }
}
