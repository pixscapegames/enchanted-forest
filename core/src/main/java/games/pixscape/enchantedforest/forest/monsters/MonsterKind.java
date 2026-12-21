package games.pixscape.enchantedforest.forest.monsters;

/** Authored resources for the two enemies sharing the same movement and combat rules. */
enum MonsterKind {
    MONSTER("monster", 2, false), SPIDER("spider", 1, true);

    final String prefix, asset, member;
    final int attackCount;
    final boolean hasDeath;
    MonsterKind(String prefix, int attackCount, boolean hasDeath) {
        this.prefix = prefix; this.attackCount = attackCount; this.hasDeath = hasDeath;
        asset = "gameobjects/" + prefix + ".gameobject";
        member = prefix + "_animation";
    }
    static boolean owns(String asset) {
        return MONSTER.asset.equals(asset) || SPIDER.asset.equals(asset);
    }
}
