package net.primeclient.config;

import com.google.gson.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Stream;

/**
 * Zentrale Config-Verwaltung für PRIME CLIENT.
 * Ordner: .minecraft/config/primeclient/{configs,themes,hud,waypoints,backups,exports}
 * Alle öffentlichen Methoden sind fehlertolerant: Fehler werden geloggt, der Client stürzt nicht ab.
 */
public final class ConfigManager {
    private static final Logger LOG = LoggerFactory.getLogger("PrimeClient/Config");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    public static final String DEFAULT_ID = "default";
    private static final long AUTO_BACKUP_INTERVAL_MS = 5 * 60_000L;
    private static final long AUTOSAVE_DELAY_MS = 1500;

    public record ImportResult(boolean ok, String id, List<String> messages) {}

    private final Path root, configsDir, themesDir, hudDir, waypointsDir, backupsDir, exportsDir, indexFile;
    private final BackupService backups;
    private final Executor mainThread;
    private final String clientVersion;

    private final Map<String, ConfigProfile> profiles = new LinkedHashMap<>();
    private final List<ConfigSection> sections = new ArrayList<>();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private final Map<String, Long> lastBackup = new HashMap<>();
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "PrimeClient-Config-Autosave");
        t.setDaemon(true);
        return t;
    });

    private ScheduledFuture<?> pendingSave;
    private String activeId = DEFAULT_ID;
    private boolean autosave = true;
    private volatile boolean applying;

    public ConfigManager(Path gameConfigDir, Executor mainThread, String clientVersion) {
        this.root = gameConfigDir.resolve("primeclient");
        this.configsDir = root.resolve("configs");
        this.themesDir = root.resolve("themes");
        this.hudDir = root.resolve("hud");
        this.waypointsDir = root.resolve("waypoints");
        this.backupsDir = root.resolve("backups");
        this.exportsDir = root.resolve("exports");
        this.indexFile = root.resolve("client.json");
        this.mainThread = mainThread;
        this.clientVersion = clientVersion;
        this.backups = new BackupService(backupsDir, 15);
        for (Path d : List.of(configsDir, themesDir, hudDir, waypointsDir, backupsDir, exportsDir)) {
            try { Files.createDirectories(d); } catch (IOException e) { LOG.error("Ordner nicht erstellbar: {}", d, e); }
        }
    }

    public void register(ConfigSection section) { sections.add(section); }
    public void addListener(Runnable r) { listeners.add(r); }
    private void fire() { for (Runnable r : listeners) { try { r.run(); } catch (Exception e) { LOG.warn("Listener-Fehler", e); } } }

    // ================= Start / Ende =================

    /** Nach dem Registrieren aller Sections aufrufen. Lädt zuletzt aktive Config. */
    public synchronized void start() {
        String lastVersion = readIndex();
        if (lastVersion != null && !lastVersion.equals(clientVersion)) {
            try {
                backups.backupDirectory(configsDir, "pre-update-" + lastVersion + "-to-" + clientVersion);
            } catch (IOException e) { LOG.warn("Update-Backup fehlgeschlagen", e); }
        }
        scanProfiles();
        if (!profiles.containsKey(DEFAULT_ID)) createFactoryProfile(DEFAULT_ID, "Standard");
        if (!profiles.containsKey(activeId)) activeId = DEFAULT_ID;
        if (!applyProfile(activeId)) {
            LOG.warn("Config {} nicht ladbar – Standard wird verwendet.", activeId);
            applyProfile(DEFAULT_ID);
            activeId = DEFAULT_ID;
        }
        writeIndex();
    }

    /** Bei CLIENT_STOPPING aufrufen. */
    public synchronized void shutdown() {
        if (pendingSave != null) pendingSave.cancel(false);
        saveActive();
        timer.shutdown();
    }

    // ================= Abfragen =================

    public synchronized List<ConfigProfile> list() {
        List<ConfigProfile> out = new ArrayList<>(profiles.values());
        out.sort(Comparator.comparing((ConfigProfile p) -> !p.id.equals(activeId)).thenComparing(p -> p.name.toLowerCase(Locale.ROOT)));
        return out;
    }

    public synchronized List<ConfigProfile> search(String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        return list().stream().filter(p -> q.isEmpty() || p.name.toLowerCase(Locale.ROOT).contains(q)).toList();
    }

    public synchronized String activeId() { return activeId; }
    public synchronized boolean autosaveEnabled() { return autosave; }
    public synchronized void setAutosave(boolean v) { autosave = v; writeIndex(); }
    public Path exportsDir() { return exportsDir; }

    // ================= Aktionen =================

    public synchronized String create(String name, boolean fromCurrent) {
        ConfigProfile p = new ConfigProfile();
        p.name = uniqueName(SafeIO.sanitizeName(name));
        p.id = ConfigProfile.newId(p.name);
        p.createdAt = System.currentTimeMillis();
        if (fromCurrent) snapshotInto(p);
        else fillDefaults(p);
        persist(p, false);
        profiles.put(p.id, p);
        fire();
        return p.id;
    }

    public synchronized boolean rename(String id, String newName) {
        ConfigProfile p = profiles.get(id);
        if (p == null) return false;
        p.name = uniqueName(SafeIO.sanitizeName(newName), id);
        if (id.equals(activeId)) saveActive(); else persist(p, false);
        fire();
        return true;
    }

    public synchronized boolean delete(String id) {
        if (DEFAULT_ID.equals(id)) return false; // Standard kann nur zurückgesetzt werden
        ConfigProfile p = profiles.get(id);
        if (p == null) return false;
        try {
            Path f = SafeIO.resolveInside(configsDir, id + ".json");
            backups.backupFile(f, "deleted");
            Files.deleteIfExists(f);
        } catch (IOException e) {
            LOG.error("Löschen fehlgeschlagen: {}", id, e);
            return false;
        }
        profiles.remove(id);
        if (id.equals(activeId)) { applyProfile(DEFAULT_ID); activeId = DEFAULT_ID; writeIndex(); }
        fire();
        return true;
    }

    public synchronized String duplicate(String id) {
        ConfigProfile src = profiles.get(id);
        if (src == null) return null;
        if (id.equals(activeId)) saveActive();
        ConfigProfile c = src.copy();
        c.name = uniqueName(SafeIO.sanitizeName(src.name + " (Kopie)"));
        c.id = ConfigProfile.newId(c.name);
        c.createdAt = c.lastSaved = System.currentTimeMillis();
        persist(c, false);
        profiles.put(c.id, c);
        fire();
        return c.id;
    }

    public synchronized boolean load(String id) {
        if (!profiles.containsKey(id)) return false;
        if (!id.equals(activeId)) saveActive(); // aktuellen Stand nicht verlieren
        boolean ok = applyProfile(id);
        if (ok) { activeId = id; writeIndex(); fire(); }
        return ok;
    }

    /** Speichert den aktuellen Live-Zustand in die aktive Config (mit Backup). */
    public synchronized void saveNow() {
        saveActive(true);
        fire();
    }

    /** Standard-Config auf Werkseinstellungen zurücksetzen und laden (alte Version bleibt als Backup). */
    public synchronized void restoreDefault() {
        if (!activeId.equals(DEFAULT_ID)) saveActive();
        ConfigProfile p = profiles.get(DEFAULT_ID);
        if (p == null) { p = new ConfigProfile(); p.id = DEFAULT_ID; p.name = "Standard"; p.createdAt = System.currentTimeMillis(); profiles.put(DEFAULT_ID, p); }
        fillDefaults(p);
        persist(p, true);
        applyProfile(DEFAULT_ID);
        activeId = DEFAULT_ID;
        writeIndex();
        fire();
    }

    // ================= Autosave =================

    /** Von SettingsSection.onChange aufgerufen. Debounced (1,5 s). */
    public synchronized void requestAutosave() {
        if (!autosave || applying) return;
        if (pendingSave != null) pendingSave.cancel(false);
        pendingSave = timer.schedule(() -> mainThread.execute(() -> {
            synchronized (this) { saveActive(); }
        }), AUTOSAVE_DELAY_MS, TimeUnit.MILLISECONDS);
    }

    // ================= Export / Import =================

    public synchronized String exportCode(String id) {
        ConfigProfile p = profiles.get(id);
        if (p == null) return null;
        if (id.equals(activeId)) snapshotInto(p);
        try { return SafeIO.encodeShare(GSON.toJson(p.toJson())); }
        catch (IOException e) { LOG.error("Export fehlgeschlagen", e); return null; }
    }

    public synchronized Path exportFile(String id) {
        ConfigProfile p = profiles.get(id);
        if (p == null) return null;
        if (id.equals(activeId)) snapshotInto(p);
        try {
            Path f = SafeIO.resolveInside(exportsDir, SafeIO.slug(p.name) + "-"
                    + DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").format(LocalDateTime.now()) + ".json");
            SafeIO.writeAtomic(f, GSON.toJson(p.toJson()));
            return f;
        } catch (IOException e) { LOG.error("Export fehlgeschlagen", e); return null; }
    }

    public synchronized List<String> listExportFiles() {
        try (Stream<Path> s = Files.list(exportsDir)) {
            return s.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".json")).sorted().toList();
        } catch (IOException e) { return List.of(); }
    }

    public synchronized ImportResult importCode(String codeOrJson) {
        try { return importJson(SafeIO.decodeShare(codeOrJson)); }
        catch (Exception e) { return new ImportResult(false, null, List.of("Import fehlgeschlagen: " + e.getMessage())); }
    }

    public synchronized ImportResult importFile(String fileNameInExportsDir) {
        try { return importJson(SafeIO.readLimited(SafeIO.resolveInside(exportsDir, fileNameInExportsDir))); }
        catch (Exception e) { return new ImportResult(false, null, List.of("Import fehlgeschlagen: " + e.getMessage())); }
    }

    private ImportResult importJson(String json) {
        try {
            ConfigValidator.Result r = ConfigValidator.validate(JsonParser.parseString(json));
            if (!r.ok()) return new ImportResult(false, null, r.problems());
            JsonObject root = r.cleaned();
            migrate(root);
            ConfigProfile p = ConfigProfile.fromJson(root);
            p.name = uniqueName(p.name);
            p.id = ConfigProfile.newId(p.name); // ID nie aus der Datei übernehmen
            p.createdAt = p.lastSaved = System.currentTimeMillis();
            persist(p, false);
            profiles.put(p.id, p);
            fire();
            return new ImportResult(true, p.id, r.warnings());
        } catch (Exception e) {
            return new ImportResult(false, null, List.of("Import fehlgeschlagen: " + e.getMessage()));
        }
    }

    // ---- Teil-Export/Import (HUD-Layouts, Themes, Waypoints) ----

    /** Schreibt einen Teil einer Section (z.B. section "hud", key "elements") in den passenden Ordner. */
    public synchronized Path exportPart(String sectionId, String key, String name) {
        Path dir = switch (sectionId) { case "gui" -> themesDir; case "hud" -> hudDir; default -> waypointsDir; };
        for (ConfigSection s : sections) {
            if (!s.id().equals(sectionId)) continue;
            JsonElement part = s.write().get(key);
            if (part == null) return null;
            JsonObject o = new JsonObject();
            o.addProperty("formatVersion", ConfigProfile.CURRENT_VERSION);
            o.addProperty("section", sectionId);
            o.addProperty("key", key);
            o.add("data", part);
            try {
                Path f = SafeIO.resolveInside(dir, SafeIO.slug(name) + ".json");
                SafeIO.writeAtomic(f, GSON.toJson(o));
                return f;
            } catch (IOException e) { LOG.error("Teil-Export fehlgeschlagen", e); }
        }
        return null;
    }

    public synchronized boolean importPart(Path file) {
        try {
            JsonObject o = JsonParser.parseString(SafeIO.readLimited(file)).getAsJsonObject();
            String sid = o.get("section").getAsString();
            String key = o.get("key").getAsString();
            JsonElement data = ConfigValidator.stripSensitive(o.get("data"));
            if (data == null) return false;
            for (ConfigSection s : sections) {
                if (s.id().equals(sid) && s instanceof SettingsSection ss) {
                    boolean ok = ss.set(key, data);
                    if (ok) requestAutosave();
                    return ok;
                }
            }
        } catch (Exception e) { LOG.warn("Teil-Import fehlgeschlagen: {}", file, e); }
        return false;
    }

    // ================= intern =================

    private void scanProfiles() {
        profiles.clear();
        try (Stream<Path> s = Files.list(configsDir)) {
            for (Path f : (Iterable<Path>) s.filter(p -> p.getFileName().toString().endsWith(".json"))::iterator) {
                String id = f.getFileName().toString().replaceAll("\\.json$", "");
                try {
                    ConfigValidator.Result r = ConfigValidator.validate(JsonParser.parseString(SafeIO.readLimited(f)));
                    if (!r.ok()) throw new IOException(String.join("; ", r.problems()));
                    migrate(r.cleaned());
                    ConfigProfile p = ConfigProfile.fromJson(r.cleaned());
                    p.id = id;
                    profiles.put(id, p);
                } catch (Exception e) {
                    LOG.warn("Defekte Config {} – wird in Backup verschoben: {}", f.getFileName(), e.getMessage());
                    backups.quarantine(f);
                }
            }
        } catch (IOException e) { LOG.error("Config-Ordner nicht lesbar", e); }
    }

    /** Versionsmigration. Pro Formatänderung einen case ergänzen. */
    private void migrate(JsonObject root) {
        int v = root.has("formatVersion") ? root.get("formatVersion").getAsInt() : 0;
        while (v < ConfigProfile.CURRENT_VERSION) {
            switch (v) {
                case 0 -> { /* v0 -> v1: keine strukturellen Änderungen */ }
                // case 1 -> { ... v1 -> v2 ... }
                default -> { }
            }
            v++;
        }
        root.addProperty("formatVersion", ConfigProfile.CURRENT_VERSION);
    }

    private boolean applyProfile(String id) {
        ConfigProfile p = profiles.get(id);
        if (p == null) return false;
        applying = true;
        try {
            for (ConfigSection s : sections) {
                try {
                    JsonElement el = p.sections.get(s.id());
                    if (el != null && el.isJsonObject()) s.read(el.getAsJsonObject()); else s.reset();
                } catch (Exception e) {
                    LOG.warn("Section {} defekt – Standardwerte werden verwendet", s.id(), e);
                    try { s.reset(); } catch (Exception ignored) { }
                }
            }
            return true;
        } finally {
            applying = false;
        }
    }

    private void saveActive() { saveActive(false); }

    private void saveActive(boolean forceBackup) {
        ConfigProfile p = profiles.get(activeId);
        if (p == null) return;
        snapshotInto(p);
        persist(p, forceBackup);
    }

    private void snapshotInto(ConfigProfile p) {
        JsonObject s = new JsonObject();
        for (ConfigSection c : sections) {
            try { s.add(c.id(), c.write()); } catch (Exception e) { LOG.warn("Section {} nicht speicherbar", c.id(), e); }
        }
        p.sections = s;
        p.meta = buildMeta(s);
        p.lastSaved = System.currentTimeMillis();
        p.clientVersion = clientVersion;
    }

    private void fillDefaults(ConfigProfile p) {
        JsonObject s = new JsonObject();
        for (ConfigSection c : sections) s.add(c.id(), c.defaults());
        p.sections = s;
        p.meta = buildMeta(s);
        p.lastSaved = System.currentTimeMillis();
        p.clientVersion = clientVersion;
    }

    private void createFactoryProfile(String id, String name) {
        ConfigProfile p = new ConfigProfile();
        p.id = id;
        p.name = name;
        p.createdAt = System.currentTimeMillis();
        fillDefaults(p);
        persist(p, false);
        profiles.put(id, p);
    }

    /** Vorschau-Daten für die Config-Karten. */
    private JsonObject buildMeta(JsonObject s) {
        JsonObject m = new JsonObject();
        try {
            JsonObject gui = s.has("gui") ? s.getAsJsonObject("gui") : new JsonObject();
            if (gui.has("theme")) m.add("theme", gui.get("theme"));
            if (gui.has("accent")) m.add("accent", gui.get("accent"));
            int on = 0;
            if (s.has("modules") && s.getAsJsonObject("modules").has("toggles")) {
                for (Map.Entry<String, JsonElement> e : s.getAsJsonObject("modules").getAsJsonObject("toggles").entrySet()) {
                    if (e.getValue().isJsonPrimitive() && e.getValue().getAsJsonPrimitive().isBoolean() && e.getValue().getAsBoolean()) on++;
                }
            }
            m.addProperty("modulesOn", on);
            int hud = 0;
            if (s.has("hud") && s.getAsJsonObject("hud").has("elements")) {
                for (Map.Entry<String, JsonElement> e : s.getAsJsonObject("hud").getAsJsonObject("elements").entrySet()) {
                    JsonElement en = e.getValue().isJsonObject() ? e.getValue().getAsJsonObject().get("enabled") : null;
                    if (en != null && en.isJsonPrimitive() && en.getAsBoolean()) hud++;
                }
            }
            m.addProperty("hudOn", hud);
        } catch (Exception ignored) { /* Vorschau ist optional */ }
        return m;
    }

    private void persist(ConfigProfile p, boolean forceBackup) {
        try {
            Path f = SafeIO.resolveInside(configsDir, p.id + ".json");
            long now = System.currentTimeMillis();
            if (Files.exists(f) && (forceBackup || now - lastBackup.getOrDefault(p.id, 0L) > AUTO_BACKUP_INTERVAL_MS)) {
                try {
                    backups.backupFile(f, forceBackup ? "manual" : "auto");
                    lastBackup.put(p.id, now);
                } catch (IOException e) { LOG.warn("Backup fehlgeschlagen für {}", p.id, e); }
            }
            SafeIO.writeAtomic(f, GSON.toJson(p.toJson()));
        } catch (Exception e) {
            LOG.error("Speichern fehlgeschlagen: {}", p.id, e);
        }
    }

    private String uniqueName(String base) { return uniqueName(base, null); }

    private String uniqueName(String base, String ignoreId) {
        Set<String> used = new HashSet<>();
        for (ConfigProfile p : profiles.values()) if (!p.id.equals(ignoreId)) used.add(p.name.toLowerCase(Locale.ROOT));
        String name = base;
        for (int i = 2; used.contains(name.toLowerCase(Locale.ROOT)); i++) name = base + " " + i;
        return name;
    }

    /** index: lastConfig, autosave, lastClientVersion. Enthält keinerlei Zugangsdaten. */
    private String readIndex() {
        try {
            if (!Files.exists(indexFile)) return null;
            JsonObject o = JsonParser.parseString(SafeIO.readLimited(indexFile)).getAsJsonObject();
            if (o.has("lastConfig")) activeId = o.get("lastConfig").getAsString().replaceAll("[^A-Za-z0-9_\\-]", "");
            if (o.has("autosave")) autosave = o.get("autosave").getAsBoolean();
            return o.has("lastClientVersion") ? o.get("lastClientVersion").getAsString() : null;
        } catch (Exception e) {
            LOG.warn("client.json defekt – wird neu erstellt", e);
            return null;
        }
    }

    private void writeIndex() {
        try {
            JsonObject o = new JsonObject();
            o.addProperty("lastConfig", activeId);
            o.addProperty("autosave", autosave);
            o.addProperty("lastClientVersion", clientVersion);
            SafeIO.writeAtomic(indexFile, GSON.toJson(o));
        } catch (IOException e) { LOG.warn("client.json nicht speicherbar", e); }
    }
}
