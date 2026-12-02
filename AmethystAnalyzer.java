package net.primeclient.amethyst;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.Registries;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.Map;

/**
 * Heuristische Einordnung eines Amethyst-Funds. Das Ergebnis ist eine Einschätzung mit Begründung,
 * kein Urteil: es gibt bewusst KEINE Kategorie "Base". Natürliche Geoden sind der Normalfall.
 *
 * Vanilla-Geode: Y -58..30, Schichten von innen nach außen: Amethyst-Block (mit Budding Amethyst),
 * Calcite, Smooth Basalt. Mineshafts/Alte Städte können Blöcke in der Nähe haben -> "weak"-Kategorie.
 */
public final class AmethystAnalyzer {
    private static final int MIN_Y = -58, MAX_Y = 30, PAD = 3, MAX_SPAN = 40;

    private static final String[] STRONG = {"glass", "concrete", "wool", "furnace", "barrel", "shulker", "hopper",
            "dispenser", "dropper", "observer", "piston", "redstone", "lever", "button", "pressure_plate", "bed",
            "sign", "door", "stairs", "slab", "bookshelf", "anvil", "crafting_table", "tnt", "brick", "carpet",
            "scaffolding", "campfire"};
    // kommen auch in Mineshafts vor -> schwächeres Indiz
    private static final String[] WEAK = {"planks", "fence", "rail", "torch", "chest", "ladder", "lantern", "cobweb"};

    private static final Map<Block, Byte> CAT = new HashMap<>(); // 0 neutral, 1 calcite, 2 basalt, 3 weak, 4 strong

    private AmethystAnalyzer() {}

    private static byte cat(Block b) {
        return CAT.computeIfAbsent(b, k -> {
            if (k == Blocks.CALCITE) return (byte) 1;
            if (k == Blocks.SMOOTH_BASALT) return (byte) 2;
            String id = Registries.BLOCK.getId(k).getPath();
            if (id.equals("cobblestone")) return (byte) 4;
            for (String s : STRONG) if (id.contains(s)) return (byte) 4;
            for (String s : WEAK) if (id.contains(s)) return (byte) 3;
            return (byte) 0;
        });
    }

    public static void analyze(World world, AmethystFinding f) {
        f.reasons.clear();
        f.calcite = f.smoothBasalt = f.foreignStrong = f.foreignWeak = 0;

        int sx = f.max.getX() - f.min.getX() + 1, sy = f.max.getY() - f.min.getY() + 1, sz = f.max.getZ() - f.min.getZ() + 1;
        boolean tooBig = sx > MAX_SPAN || sy > MAX_SPAN || sz > MAX_SPAN;
        boolean partial = false;

        if (!tooBig) {
            int x0 = f.min.getX() - PAD, x1 = f.max.getX() + PAD, y0 = Math.max(world.getBottomY(), f.min.getY() - PAD),
                    y1 = Math.min(world.getTopYInclusive(), f.max.getY() + PAD), z0 = f.min.getZ() - PAD, z1 = f.max.getZ() + PAD;
            for (int cx = x0 >> 4; cx <= x1 >> 4; cx++)
                for (int cz = z0 >> 4; cz <= z1 >> 4; cz++)
                    if (!world.getChunkManager().isChunkLoaded(cx, cz)) partial = true;

            BlockPos.Mutable m = new BlockPos.Mutable();
            for (int x = x0; x <= x1; x++)
                for (int z = z0; z <= z1; z++) {
                    if (!world.getChunkManager().isChunkLoaded(x >> 4, z >> 4)) continue;
                    for (int y = y0; y <= y1; y++) {
                        BlockState st = world.getBlockState(m.set(x, y, z));
                        if (st.isAir()) continue;
                        switch (cat(st.getBlock())) {
                            case 1 -> f.calcite++;
                            case 2 -> f.smoothBasalt++;
                            case 3 -> f.foreignWeak++;
                            case 4 -> f.foreignStrong++;
                            default -> { }
                        }
                    }
                }
        } else {
            f.reasons.add("Ausdehnung > " + MAX_SPAN + " Blöcke – Schalenanalyse übersprungen.");
        }

        int budding = f.count(AmethystKind.BUDDING_AMETHYST);
        int blocks = f.count(AmethystKind.AMETHYST_BLOCK);
        int cy = f.center().getY();
        boolean inRange = cy >= MIN_Y - 2 && cy <= MAX_Y + 2;
        boolean shell = f.calcite >= 6 && f.smoothBasalt >= 8;

        if (budding > 0) f.reasons.add("Budding Amethyst vorhanden (" + budding + ").");
        if (blocks > 0) f.reasons.add("Amethyst-Blöcke: " + blocks + ".");
        f.reasons.add(shell ? "Calcite/Smooth-Basalt-Schale gefunden (" + f.calcite + "/" + f.smoothBasalt + ")."
                : "Keine vollständige Calcite/Smooth-Basalt-Schale (" + f.calcite + "/" + f.smoothBasalt + ").");
        f.reasons.add(inRange ? "Höhe Y=" + cy + " liegt im Geoden-Bereich." : "Höhe Y=" + cy + " liegt außerhalb des Geoden-Bereichs (-58..30).");
        if (f.foreignStrong > 0) f.reasons.add(f.foreignStrong + " eindeutig künstliche Blöcke in der Nähe.");
        if (f.foreignWeak > 0) f.reasons.add(f.foreignWeak + " Blöcke wie Planks/Schienen/Fackeln – kann auch eine Mineshaft sein.");

        AmethystFinding.Verdict v;
        double conf;
        if (f.foreignStrong >= 2 || (f.foreignStrong >= 1 && !shell) || f.foreignWeak >= 8) {
            v = AmethystFinding.Verdict.POSSIBLE_PLAYER_MODIFICATION;
            conf = Math.min(0.85, 0.45 + 0.08 * f.foreignStrong + 0.02 * f.foreignWeak);
        } else if (shell && inRange && budding > 0) {
            v = AmethystFinding.Verdict.NATURAL_GEODE;
            conf = Math.min(0.95, 0.6 + 0.05 * Math.min(blocks, 8));
        } else if (shell && inRange) {
            v = AmethystFinding.Verdict.POSSIBLE_PLAYER_MODIFICATION;
            conf = 0.4;
            f.reasons.add("Schale vorhanden, aber kein Budding Amethyst – eventuell abgebaut.");
        } else if (f.total() < 4 && !shell) {
            v = AmethystFinding.Verdict.UNDETERMINED;
            conf = 0.2;
            f.reasons.add("Zu wenige Blöcke für eine Einordnung (evtl. nur Teil einer Geode).");
        } else {
            v = AmethystFinding.Verdict.UNUSUAL_STRUCTURE;
            conf = 0.5;
        }

        if (partial) {
            f.status = AmethystFinding.Status.SCANNING;
            f.reasons.add("Umgebung teilweise nicht geladen – Ergebnis vorläufig.");
            conf *= 0.7;
        } else {
            f.status = AmethystFinding.Status.ANALYZED;
        }
        f.verdict = v;
        f.confidence = conf;
    }
}
