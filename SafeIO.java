package net.primeclient.config;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Base64;
import java.util.Locale;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Sichere Dateioperationen: atomar schreiben, Größen begrenzen, Path-Traversal verhindern. */
public final class SafeIO {
    public static final long MAX_BYTES = 5L * 1024 * 1024;
    public static final String SHARE_PREFIX = "PRIME1:";

    private SafeIO() {}

    /** Schreibt in eine Temp-Datei und verschiebt sie atomar -> nie halb geschriebene Configs. */
    public static void writeAtomic(Path target, String content) throws IOException {
        Path parent = target.toAbsolutePath().getParent();
        Files.createDirectories(parent);
        Path tmp = Files.createTempFile(parent, target.getFileName().toString(), ".tmp");
        try {
            Files.writeString(tmp, content, StandardCharsets.UTF_8);
            try {
                Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    public static String readLimited(Path p) throws IOException {
        if (Files.size(p) > MAX_BYTES) throw new IOException("Datei zu groß: " + p.getFileName());
        return Files.readString(p, StandardCharsets.UTF_8);
    }

    /** Löst einen Dateinamen innerhalb von dir auf und verhindert Ausbrechen (../). */
    public static Path resolveInside(Path dir, String fileName) throws IOException {
        Path base = dir.toAbsolutePath().normalize();
        Path resolved = base.resolve(fileName).normalize();
        if (!resolved.startsWith(base)) throw new IOException("Ungültiger Pfad: " + fileName);
        return resolved;
    }

    public static String sanitizeName(String raw) {
        if (raw == null) return "Config";
        String s = raw.replaceAll("\\p{Cntrl}", "").trim();
        if (s.length() > 48) s = s.substring(0, 48).trim();
        return s.isEmpty() ? "Config" : s;
    }

    public static String slug(String name) {
        String s = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (s.isEmpty()) s = "config";
        return s.length() > 24 ? s.substring(0, 24) : s;
    }

    /** Teilbarer Code: PRIME1:<base64(gzip(json))> */
    public static String encodeShare(String json) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(bos)) {
            gz.write(json.getBytes(StandardCharsets.UTF_8));
        }
        return SHARE_PREFIX + Base64.getEncoder().encodeToString(bos.toByteArray());
    }

    /** Akzeptiert Roh-JSON oder Share-Code; begrenzt die entpackte Größe (Zip-Bomb-Schutz). */
    public static String decodeShare(String input) throws IOException {
        String c = input == null ? "" : input.trim();
        if (c.startsWith("{")) {
            if (c.length() > MAX_BYTES) throw new IOException("Eingabe zu groß");
            return c;
        }
        if (!c.startsWith(SHARE_PREFIX)) throw new IOException("Unbekanntes Format");
        byte[] raw;
        try {
            raw = Base64.getDecoder().decode(c.substring(SHARE_PREFIX.length()).replaceAll("\\s", ""));
        } catch (IllegalArgumentException e) {
            throw new IOException("Ungültiger Code");
        }
        try (GZIPInputStream gz = new GZIPInputStream(new ByteArrayInputStream(raw))) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            long total = 0;
            int n;
            while ((n = gz.read(buf)) > 0) {
                total += n;
                if (total > MAX_BYTES) throw new IOException("Entpackte Daten zu groß");
                out.write(buf, 0, n);
            }
            return out.toString(StandardCharsets.UTF_8);
        }
    }
}
