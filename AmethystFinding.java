package net.primeclient.amethyst;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;

import java.util.*;

/** Ein zusammenhängender Amethyst-Fund (Geode oder Struktur) samt Analyse. Bewertet nie "Base". */
public final class AmethystFinding {
    public enum Verdict {
        NATURAL_GEODE("Natürliche Geode"),
        UNUSUAL_STRUCTURE("Ungewöhnliche Struktur"),
        POSSIBLE_PLAYER_MODIFICATION("Mögliche Spieler-Veränderung"),
        UNDETERMINED("Unklar");

        public final String label;
        Verdict(String label) { this.label = label; }
    }

    public enum Status {
        QUEUED("Wartet"), SCANNING("Scannt (unvollständig)"), ANALYZED("Analysiert");

        public final String label;
        Status(String label) { this.label = label; }
    }

    public final Map<BlockPos, AmethystKind> hits = new HashMap<>();
    public final EnumMap<AmethystKind, Integer> counts = new EnumMap<>(AmethystKind.class);
    public final List<String> reasons = new ArrayList<>();
    public final long foundAt = System.currentTimeMillis();

    public BlockPos min, max;
    public int calcite, smoothBasalt, foreignStrong, foreignWeak;
    public Verdict verdict = Verdict.UNDETERMINED;
    public Status status = Status.QUEUED;
    public double confidence;

    public void add(BlockPos pos, AmethystKind kind) {
        hits.put(pos, kind);
        recompute();
    }

    public void absorb(AmethystFinding other) {
        hits.putAll(other.hits);
        recompute();
    }

    private void recompute() {
        counts.clear();
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (Map.Entry<BlockPos, AmethystKind> e : hits.entrySet()) {
            BlockPos p = e.getKey();
            counts.merge(e.getValue(), 1, Integer::sum);
            minX = Math.min(minX, p.getX()); minY = Math.min(minY, p.getY()); minZ = Math.min(minZ, p.getZ());
            maxX = Math.max(maxX, p.getX()); maxY = Math.max(maxY, p.getY()); maxZ = Math.max(maxZ, p.getZ());
        }
        min = new BlockPos(minX, minY, minZ);
        max = new BlockPos(maxX, maxY, maxZ);
    }

    public int count(AmethystKind k) { return counts.getOrDefault(k, 0); }
    public int total() { return hits.size(); }

    public BlockPos center() {
        return new BlockPos((min.getX() + max.getX()) / 2, (min.getY() + max.getY()) / 2, (min.getZ() + max.getZ()) / 2);
    }

    public ChunkPos chunk() {
        BlockPos c = center();
        return new ChunkPos(c.getX() >> 4, c.getZ() >> 4);
    }

    public double distanceTo(double x, double y, double z) {
        BlockPos c = center();
        double dx = c.getX() + 0.5 - x, dy = c.getY() + 0.5 - y, dz = c.getZ() + 0.5 - z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** Liegen die Bounding-Boxen (mit pad Blöcken Abstand) beieinander? */
    public boolean near(AmethystFinding o, int pad) {
        return min.getX() - pad <= o.max.getX() && max.getX() + pad >= o.min.getX()
                && min.getY() - pad <= o.max.getY() && max.getY() + pad >= o.min.getY()
                && min.getZ() - pad <= o.max.getZ() && max.getZ() + pad >= o.min.getZ();
    }
}
