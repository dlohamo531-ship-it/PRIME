package net.primeclient.amethyst;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.block.BlockState;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.WorldChunk;
import net.primeclient.analysis.AnalysisHub;
import net.primeclient.config.SettingsSection;

import java.util.*;

/** Scannt geladene Chunks nach Amethyst, gruppiert Treffer zu Funden und analysiert sie. */
public final class AmethystScanner implements AnalysisHub.Detector {
    private final SettingsSection cfg;
    private final ArrayDeque<ChunkPos> queue = new ArrayDeque<>();
    private final Set<Long> queued = new HashSet<>();
    private final List<AmethystFinding> findings = new ArrayList<>();
    private AmethystFinding last;
    private long lastNotifyMs;
    private int tickCounter;

    public AmethystScanner(SettingsSection amethystCfg) { this.cfg = amethystCfg; }

    // ---------- Events (aus Fabric-Callbacks) ----------
    public synchronized void onChunkLoad(ChunkPos pos) {
        if (cfg.getBool("enabled") && queued.add(pos.toLong())) queue.add(pos);
    }

    public synchronized void onChunkUnload(ChunkPos pos) { queued.remove(pos.toLong()); }

    public synchronized void reset() {
        queue.clear(); queued.clear(); findings.clear(); last = null;
    }

    public synchronized void tick(MinecraftClient mc) {
        ClientWorld w = mc.world;
        ClientPlayerEntity pl = mc.player;
        if (w == null || pl == null || !cfg.getBool("enabled")) return;

        ChunkPos pc = pl.getChunkPos();
        int pcx = pc.getStartX() >> 4, pcz = pc.getStartZ() >> 4;
        int range = cfg.getInt("scanRangeChunks");
        int budget = Math.max(1, cfg.getInt("scanChunksPerTick"));
        while (budget-- > 0 && !queue.isEmpty()) {
            ChunkPos cp = queue.poll();
            int cx = cp.getStartX() >> 4, cz = cp.getStartZ() >> 4;
            if (Math.max(Math.abs(cx - pcx), Math.abs(cz - pcz)) > range) { queued.remove(cp.toLong()); continue; }
            WorldChunk ch = w.getChunkManager().getWorldChunk(cx, cz);
            if (ch != null) scanChunk(mc, w, ch);
        }
        // unvollständige Funde erneut analysieren, sobald Nachbarchunks geladen sind
        if (++tickCounter % 40 == 0) {
            for (AmethystFinding f : findings) if (f.status != AmethystFinding.Status.ANALYZED) AmethystAnalyzer.analyze(w, f);
        }
    }

    // ---------- Scan ----------
    private void scanChunk(MinecraftClient mc, ClientWorld w, WorldChunk ch) {
        int cx = ch.getPos().getStartX() >> 4, cz = ch.getPos().getStartZ() >> 4;
        ChunkSection[] secs = ch.getSectionArray();
        int bottom = w.getBottomSectionCoord();
        List<BlockPos> pts = new ArrayList<>();
        List<AmethystKind> kinds = new ArrayList<>();

        for (int i = 0; i < secs.length; i++) {
            ChunkSection s = secs[i];
            if (s == null || !s.hasAny(AmethystKind::isAmethyst)) continue; // schneller Palette-Check
            int baseY = (bottom + i) << 4;
            for (int x = 0; x < 16; x++)
                for (int y = 0; y < 16; y++)
                    for (int z = 0; z < 16; z++) {
                        BlockState st = s.getBlockState(x, y, z);
                        AmethystKind k = AmethystKind.of(st);
                        if (k == null || !cfg.getBool("detect." + k.settingKey)) continue;
                        pts.add(new BlockPos((cx << 4) + x, baseY + y, (cz << 4) + z));
                        kinds.add(k);
                    }
        }
        if (pts.isEmpty()) return;

        for (List<Integer> comp : cluster(pts)) {
            AmethystFinding nf = new AmethystFinding();
            for (int idx : comp) nf.add(pts.get(idx), kinds.get(idx));

            // mit bestehenden, angrenzenden Funden verschmelzen (Geoden über Chunkgrenzen)
            List<AmethystFinding> overlapped = new ArrayList<>();
            for (AmethystFinding o : findings) if (o.near(nf, 3)) overlapped.add(o);
            for (AmethystFinding o : overlapped) { nf.absorb(o); findings.remove(o); }

            AmethystAnalyzer.analyze(w, nf);
            findings.add(nf);
            last = nf;
            if (overlapped.isEmpty()) notifyFind(mc, nf);
        }
    }

    /** Union-Find über Chebyshev-Abstand <= 3, räumlich gehasht (Zellen 4x4x4). */
    private static List<List<Integer>> cluster(List<BlockPos> pts) {
        int n = pts.size();
        int[] parent = new int[n];
        for (int i = 0; i < n; i++) parent[i] = i;
        Map<Long, List<Integer>> grid = new HashMap<>();
        for (int i = 0; i < n; i++) {
            BlockPos p = pts.get(i);
            grid.computeIfAbsent(BlockPos.asLong(p.getX() >> 2, p.getY() >> 2, p.getZ() >> 2), k -> new ArrayList<>()).add(i);
        }
        for (int i = 0; i < n; i++) {
            BlockPos p = pts.get(i);
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                List<Integer> cell = grid.get(BlockPos.asLong((p.getX() >> 2) + dx, (p.getY() >> 2) + dy, (p.getZ() >> 2) + dz));
                if (cell == null) continue;
                for (int j : cell) {
                    BlockPos q = pts.get(j);
                    if (Math.max(Math.abs(p.getX() - q.getX()), Math.max(Math.abs(p.getY() - q.getY()), Math.abs(p.getZ() - q.getZ()))) <= 3) {
                        parent[find(parent, i)] = find(parent, j);
                    }
                }
            }
        }
        Map<Integer, List<Integer>> groups = new HashMap<>();
        for (int i = 0; i < n; i++) groups.computeIfAbsent(find(parent, i), k -> new ArrayList<>()).add(i);
        return new ArrayList<>(groups.values());
    }

    private static int find(int[] p, int i) {
        while (p[i] != i) { p[i] = p[p[i]]; i = p[i]; }
        return i;
    }

    // ---------- Benachrichtigung ----------
    private void notifyFind(MinecraftClient mc, AmethystFinding f) {
        if (!cfg.getBool("notify.enabled") || mc.player == null) return;
        long now = System.currentTimeMillis();
        if (now - lastNotifyMs < cfg.getInt("notify.cooldownSeconds") * 1000L) return;
        lastNotifyMs = now;
        BlockPos c = f.center();
        if (cfg.getBool("notify.chat")) {
            double d = f.distanceTo(mc.player.getX(), mc.player.getY(), mc.player.getZ());
            mc.player.sendMessage(Text.literal(String.format("[PRIME] Amethyst: %s @ %d %d %d (%.0fm)",
                    f.verdict.label, c.getX(), c.getY(), c.getZ(), d)), false);
        }
        if (cfg.getBool("notify.sound")) {
            mc.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME,
                    1.0f, (float) cfg.getDouble("notify.volume")));
        }
    }

    // ---------- Daten für HUD ----------
    public synchronized int geodeCount() {
        int n = 0;
        for (AmethystFinding f : findings) if (f.verdict == AmethystFinding.Verdict.NATURAL_GEODE) n++;
        return n;
    }

    public synchronized int clusterCount() {
        int n = 0;
        for (AmethystFinding f : findings) n += f.count(AmethystKind.CLUSTER);
        return n;
    }

    public synchronized AmethystFinding last() { return last; }
    public synchronized List<AmethystFinding> findings() { return new ArrayList<>(findings); }

    public synchronized String notificationStatus() {
        if (!cfg.getBool("notify.enabled")) return "AUS";
        long left = cfg.getInt("notify.cooldownSeconds") * 1000L - (System.currentTimeMillis() - lastNotifyMs);
        return left > 0 ? "AN (Cooldown " + (left / 1000 + 1) + "s)" : "AN";
    }

    // ---------- Detector-Adapter für den AnalysisHub ----------
    @Override public String id() { return "amethyst"; }
    @Override public String displayName() { return "Amethyst"; }

    @Override
    public synchronized List<AnalysisHub.Result> results() {
        List<AnalysisHub.Result> out = new ArrayList<>();
        for (AmethystFinding f : findings) {
            // Natürliche Geoden sind nur INFO – kein automatischer "Base"-Verdacht.
            AnalysisHub.Severity sev = switch (f.verdict) {
                case NATURAL_GEODE, UNDETERMINED -> AnalysisHub.Severity.INFO;
                case UNUSUAL_STRUCTURE -> AnalysisHub.Severity.NOTICE;
                case POSSIBLE_PLAYER_MODIFICATION -> AnalysisHub.Severity.NOTICE;
            };
            out.add(new AnalysisHub.Result("amethyst", f.verdict.label, f.center(), sev,
                    String.join(" ", f.reasons), f.foundAt));
        }
        return out;
    }
}
