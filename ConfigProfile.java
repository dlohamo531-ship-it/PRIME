package net.primeclient.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.UUID;

/** Eine benannte Konfiguration (eine JSON-Datei in configs/). */
public final class ConfigProfile {
    /** Erhöhen, wenn sich das Dateiformat ändert, und in ConfigManager.migrate() einen Schritt ergänzen. */
    public static final int CURRENT_VERSION = 1;

    public int formatVersion = CURRENT_VERSION;
    public String id;
    public String name = "Config";
    public String clientVersion = "";
    public long createdAt;
    public long lastSaved;
    /** Daten für die Vorschau in der Config-UI (Theme, Akzentfarbe, Anzahl aktiver Module ...). */
    public JsonObject meta = new JsonObject();
    public JsonObject sections = new JsonObject();

    public static String newId(String name) {
        return SafeIO.slug(name) + "-" + UUID.randomUUID().toString().substring(0, 6);
    }

    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("formatVersion", formatVersion);
        o.addProperty("name", name);
        o.addProperty("clientVersion", clientVersion);
        o.addProperty("createdAt", createdAt);
        o.addProperty("lastSaved", lastSaved);
        o.add("meta", meta);
        o.add("sections", sections);
        return o;
    }

    public static ConfigProfile fromJson(JsonObject o) {
        ConfigProfile p = new ConfigProfile();
        p.formatVersion = num(o, "formatVersion", CURRENT_VERSION);
        p.name = SafeIO.sanitizeName(str(o, "name", "Config"));
        p.clientVersion = str(o, "clientVersion", "");
        p.createdAt = num(o, "createdAt", System.currentTimeMillis());
        p.lastSaved = num(o, "lastSaved", p.createdAt);
        JsonElement m = o.get("meta");
        p.meta = m != null && m.isJsonObject() ? m.getAsJsonObject() : new JsonObject();
        JsonElement s = o.get("sections");
        p.sections = s != null && s.isJsonObject() ? s.getAsJsonObject() : new JsonObject();
        return p;
    }

    public ConfigProfile copy() {
        ConfigProfile c = fromJson(toJson().deepCopy());
        c.id = id;
        return c;
    }

    private static long num(JsonObject o, String k, long def) {
        JsonElement e = o.get(k);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber() ? e.getAsLong() : def;
    }

    private static String str(JsonObject o, String k, String def) {
        JsonElement e = o.get(k);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString() ? e.getAsString() : def;
    }
}
