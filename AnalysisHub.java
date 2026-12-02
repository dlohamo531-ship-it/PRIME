package net.primeclient.analysis;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Gemeinsame Übersicht aller Analyseergebnisse von PRIME CHUNK
 * (Redstone, Spawner, Structure, Block Pattern, Chunk Scanner, Amethyst).
 *
 * Wichtig: Der Hub bewertet NICHT automatisch, ob etwas ein "Base-Fund" ist. Er gruppiert Ergebnisse
 * nur pro Chunk und zeigt, welche Detektoren dort etwas gemeldet haben. Die Einordnung bleibt beim Nutzer.
 */
public final class AnalysisHub {
    public enum Severity { INFO, NOTICE, ATTENTION }

    public record Result(String detectorId, String title, BlockPos pos, Severity severity, String detail, long time) {
        public ChunkPos chunk() { return new ChunkPos(pos.getX() >> 4, pos.getZ() >> 4); }
    }

    /** Jeder bestehende Detektor implementiert dieses Interface (Adapter genügt). */
    public interface Detector {
        String id();
        String displayName();
        List<Result> results();
    }

    public record ChunkOverview(ChunkPos chunk, List<Result> results, Set<String> detectors, Severity maxSeverity) {}

    private final List<Detector> detectors = new ArrayList<>();

    public void register(Detector d) { detectors.add(d); }

    public List<Result> all() {
        List<Result> out = new ArrayList<>();
        for (Detector d : detectors) {
            try { out.addAll(d.results()); } catch (Exception ignored) { /* ein defekter Detektor darf die Übersicht nicht stoppen */ }
        }
        out.sort(Comparator.comparingLong(Result::time).reversed());
        return out;
    }

    /** Pro Chunk gruppiert; Sortierung: höchste Severity, dann Anzahl unterschiedlicher Detektoren. */
    public List<ChunkOverview> overview() {
        Map<Long, List<Result>> byChunk = all().stream().collect(Collectors.groupingBy(r -> r.chunk().toLong()));
        List<ChunkOverview> out = new ArrayList<>();
        for (List<Result> rs : byChunk.values()) {
            Set<String> ids = rs.stream().map(Result::detectorId).collect(Collectors.toCollection(TreeSet::new));
            Severity max = rs.stream().map(Result::severity).max(Comparator.naturalOrder()).orElse(Severity.INFO);
            out.add(new ChunkOverview(rs.get(0).chunk(), rs, ids, max));
        }
        out.sort(Comparator.comparing(ChunkOverview::maxSeverity).reversed()
                .thenComparing(o -> -o.detectors().size()));
        return out;
    }

    public Map<String, Integer> countsPerDetector() {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (Detector d : detectors) {
            try { m.put(d.displayName(), d.results().size()); } catch (Exception e) { m.put(d.displayName(), 0); }
        }
        return m;
    }
}
