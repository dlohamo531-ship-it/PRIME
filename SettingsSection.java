package net.primeclient.config;

import com.google.gson.*;

import java.util.*;

/**
 * Ein speicherbarer Einstellungsbereich (GUI, HUD, Module, PRIME CHUNK, ...).
 * Jedes Subsystem registriert genau eine Section beim ConfigManager.
 */
public class SettingsSection implements ConfigSection {
    private static final int MAX_DEPTH = 8, MAX_ARRAY = 2000, MAX_KEYS = 512, MAX_STR = 512;

    private final String id;
    private final JsonObject defaults;
    private final Map<String, double[]> ranges = new HashMap<>();
    private final Set<String> openPaths = new HashSet<>();
    private JsonObject data;
    private Runnable onChange = () -> {};

    public SettingsSection(String id, JsonObject defaults) {
        this.id = id;
        this.defaults = defaults.deepCopy();
        this.data = defaults.deepCopy();
    }

    /** Wertebereich für alle Zahlen mit diesem Schlüsselnamen (z.B. "opacity" 0..1). */
    public SettingsSection range(String leaf, double min, double max) {
        ranges.put(leaf, new double[]{min, max});
        return this;
    }

    /** Objekte, in die zur Laufzeit neue Schlüssel eingefügt werden dürfen (z.B. "hud.elements"). */
    public SettingsSection open(String... paths) {
        openPaths.addAll(Arrays.asList(paths));
        return this;
    }

    public SettingsSection onChange(Runnable r) {
        this.onChange = r;
        return this;
    }

    @Override public String id() { return id; }
    @Override public JsonObject defaults() { return defaults.deepCopy(); }
    @Override public synchronized JsonObject write() { return data.deepCopy(); }

    /** Lädt Daten fehlertolerant: fehlende/falsch typisierte Werte -> Default, Zahlen geklammert. */
    @Override
    public synchronized void read(JsonObject json) {
        data = merge(defaults, json == null ? new JsonObject() : json, "", 0);
    }

    // ---------- Zugriff ----------
    public synchronized JsonElement get(String path) {
        JsonElement e = find(data, path);
        return e == null ? null : e.deepCopy();
    }

    public boolean getBool(String path) {
        JsonElement e = get(path);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean() && e.getAsBoolean();
    }

    public double getDouble(String path) {
        JsonElement e = get(path);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber() ? e.getAsDouble() : 0;
    }

    public int getInt(String path) { return (int) Math.round(getDouble(path)); }

    public String getString(String path) {
        JsonElement e = get(path);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : "";
    }

    public JsonArray getArray(String path) {
        JsonElement e = get(path);
        return e != null && e.isJsonArray() ? e.getAsJsonArray() : new JsonArray();
    }

    public boolean setBool(String path, boolean v) { return set(path, new JsonPrimitive(v)); }
    public boolean setNumber(String path, double v) { return set(path, new JsonPrimitive(v)); }
    public boolean setString(String path, String v) { return set(path, new JsonPrimitive(v)); }

    /** Setzt einen Wert (typgeprüft, geklammert). Löst Autosave über onChange aus. */
    public boolean set(String path, JsonElement value) {
        synchronized (this) {
            String[] p = path.split("\\.");
            for (String seg : p) if (!validKey(seg)) return false;
            JsonElement def = find(defaults, path);
            if (def == null && !isOpen(p)) return false;
            if (def != null && !sameKind(def, value)) return false;
            JsonElement clean = sanitize(value, p[p.length - 1], 0);
            JsonObject cur = data;
            for (int i = 0; i < p.length - 1; i++) {
                JsonElement n = cur.get(p[i]);
                if (!(n instanceof JsonObject)) {
                    n = new JsonObject();
                    cur.add(p[i], n);
                }
                cur = (JsonObject) n;
            }
            cur.add(p[p.length - 1], clean);
        }
        onChange.run();
        return true;
    }

    // ---------- intern ----------
    private boolean isOpen(String[] p) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < p.length - 1; i++) {
            if (i > 0) sb.append('.');
            sb.append(p[i]);
            if (openPaths.contains(sb.toString())) return true;
        }
        return false;
    }

    private static JsonElement find(JsonObject root, String path) {
        JsonElement cur = root;
        for (String seg : path.split("\\.")) {
            if (!(cur instanceof JsonObject o) || !o.has(seg)) return null;
            cur = o.get(seg);
        }
        return cur;
    }

    private static boolean validKey(String k) { return k.matches("[A-Za-z0-9_\\-]{1,48}"); }

    private static boolean sameKind(JsonElement a, JsonElement b) {
        if (a.isJsonPrimitive() && b.isJsonPrimitive()) {
            JsonPrimitive x = a.getAsJsonPrimitive(), y = b.getAsJsonPrimitive();
            return (x.isBoolean() && y.isBoolean()) || (x.isNumber() && y.isNumber()) || (x.isString() && y.isString());
        }
        return (a.isJsonObject() && b.isJsonObject()) || (a.isJsonArray() && b.isJsonArray());
    }

    private JsonObject merge(JsonObject def, JsonObject in, String prefix, int depth) {
        JsonObject out = new JsonObject();
        for (Map.Entry<String, JsonElement> e : def.entrySet()) {
            String k = e.getKey();
            String path = prefix.isEmpty() ? k : prefix + "." + k;
            out.add(k, mergeValue(e.getValue(), in.get(k), path, k, depth + 1));
        }
        if (openPaths.contains(prefix)) {
            int n = 0;
            for (Map.Entry<String, JsonElement> e : in.entrySet()) {
                if (def.has(e.getKey()) || !validKey(e.getKey())) continue;
                if (n++ >= MAX_KEYS) break;
                out.add(e.getKey(), sanitize(e.getValue(), e.getKey(), depth + 1));
            }
        }
        return out;
    }

    private JsonElement mergeValue(JsonElement d, JsonElement in, String path, String leaf, int depth) {
        if (in == null || depth > MAX_DEPTH || !sameKind(d, in)) return d.deepCopy();
        if (d.isJsonObject()) return merge(d.getAsJsonObject(), in.getAsJsonObject(), path, depth);
        return sanitize(in, leaf, depth);
    }

    private JsonElement sanitize(JsonElement e, String leaf, int depth) {
        if (e == null || e.isJsonNull() || depth > MAX_DEPTH) return JsonNull.INSTANCE;
        if (e.isJsonPrimitive()) {
            JsonPrimitive p = e.getAsJsonPrimitive();
            if (p.isBoolean()) return p;
            if (p.isNumber()) {
                double d = p.getAsDouble();
                if (!Double.isFinite(d)) return new JsonPrimitive(0);
                double[] r = ranges.get(leaf);
                if (r != null) d = Math.max(r[0], Math.min(r[1], d));
                return (d == Math.rint(d) && Math.abs(d) < 1e9) ? new JsonPrimitive((long) d) : new JsonPrimitive(d);
            }
            String s = p.getAsString();
            return new JsonPrimitive(s.length() > MAX_STR ? s.substring(0, MAX_STR) : s);
        }
        if (e.isJsonArray()) {
            JsonArray out = new JsonArray();
            int n = 0;
            for (JsonElement x : e.getAsJsonArray()) {
                if (n++ >= MAX_ARRAY) break;
                out.add(sanitize(x, leaf, depth + 1));
            }
            return out;
        }
        JsonObject out = new JsonObject();
        int n = 0;
        for (Map.Entry<String, JsonElement> en : e.getAsJsonObject().entrySet()) {
            if (n++ >= MAX_KEYS) break;
            if (!validKey(en.getKey())) continue;
            out.add(en.getKey(), sanitize(en.getValue(), en.getKey(), depth + 1));
        }
        return out;
    }
}
