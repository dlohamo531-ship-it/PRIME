package net.primeclient.config;

import java.io.IOException;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** Erstellt Backups vor dem Überschreiben/Löschen und vor Client-Updates. */
public final class BackupService {
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");

    private final Path dir;
    private final int keepPerConfig;

    public BackupService(Path dir, int keepPerConfig) {
        this.dir = dir;
        this.keepPerConfig = keepPerConfig;
    }

    /** Kopiert eine einzelne Datei nach backups/<name>.<tag>.<zeit>.json.bak */
    public Path backupFile(Path file, String tag) throws IOException {
        if (!Files.isRegularFile(file)) return null;
        Files.createDirectories(dir);
        String base = file.getFileName().toString().replaceAll("\\.json$", "");
        Path target = dir.resolve(base + "." + tag + "." + TS.format(LocalDateTime.now()) + ".json.bak");
        Files.copy(file, target, StandardCopyOption.REPLACE_EXISTING);
        prune(base);
        return target;
    }

    /** Kopiert einen ganzen Ordner (z.B. vor einem Client-Update) nach backups/<zeit>-<grund>/ */
    public Path backupDirectory(Path src, String reason) throws IOException {
        if (!Files.isDirectory(src)) return null;
        String safe = reason.replaceAll("[^A-Za-z0-9._-]", "_");
        Path target = dir.resolve(TS.format(LocalDateTime.now()) + "-" + safe);
        try (Stream<Path> walk = Files.walk(src)) {
            for (Path p : (Iterable<Path>) walk::iterator) {
                Path dest = target.resolve(src.relativize(p).toString());
                if (Files.isDirectory(p)) Files.createDirectories(dest);
                else {
                    Files.createDirectories(dest.getParent());
                    Files.copy(p, dest, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
        return target;
    }

    /** Verschiebt eine defekte Datei nach backups/ (mit .corrupt), damit sie nie verloren geht. */
    public void quarantine(Path file) {
        try {
            Files.createDirectories(dir);
            Files.move(file, dir.resolve(file.getFileName() + ".corrupt." + TS.format(LocalDateTime.now())),
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) {
            // Quarantäne ist best effort – der Client darf deswegen nicht abstürzen.
        }
    }

    private void prune(String base) throws IOException {
        try (Stream<Path> s = Files.list(dir)) {
            List<Path> mine = s.filter(p -> p.getFileName().toString().startsWith(base + ".")
                            && p.getFileName().toString().endsWith(".json.bak"))
                    .sorted(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed())
                    .toList();
            for (int i = keepPerConfig; i < mine.size(); i++) Files.deleteIfExists(mine.get(i));
        }
    }
}
