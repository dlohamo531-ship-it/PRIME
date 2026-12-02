package net.primeclient.amethyst;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;

/** Die erkannten Amethyst-Blocktypen. settingKey entspricht amethyst.detect.<key> in der Config. */
public enum AmethystKind {
    AMETHYST_BLOCK("Amethyst Block", "block"),
    BUDDING_AMETHYST("Budding Amethyst", "budding"),
    SMALL_BUD("Small Amethyst Bud", "smallBud"),
    MEDIUM_BUD("Medium Amethyst Bud", "mediumBud"),
    LARGE_BUD("Large Amethyst Bud", "largeBud"),
    CLUSTER("Amethyst Cluster", "cluster");

    public final String label;
    public final String settingKey;

    AmethystKind(String label, String settingKey) {
        this.label = label;
        this.settingKey = settingKey;
    }

    public static AmethystKind of(BlockState s) {
        if (s.isOf(Blocks.AMETHYST_BLOCK)) return AMETHYST_BLOCK;
        if (s.isOf(Blocks.BUDDING_AMETHYST)) return BUDDING_AMETHYST;
        if (s.isOf(Blocks.SMALL_AMETHYST_BUD)) return SMALL_BUD;
        if (s.isOf(Blocks.MEDIUM_AMETHYST_BUD)) return MEDIUM_BUD;
        if (s.isOf(Blocks.LARGE_AMETHYST_BUD)) return LARGE_BUD;
        if (s.isOf(Blocks.AMETHYST_CLUSTER)) return CLUSTER;
        return null;
    }

    public static boolean isAmethyst(BlockState s) { return of(s) != null; }
}
