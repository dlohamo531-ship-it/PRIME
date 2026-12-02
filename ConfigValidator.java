package net.primeclient.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.*;
import java.util.regex.Pattern;

/** Validiert Config-Dateien (Dateien und Importe) und entfernt Zugangsdaten/Tokens. */
public final class ConfigValidator {
    public record Result(boolean ok, List<String> problems, List<String> warnings, JsonObject cleaned) {}

    private static final Pattern JWT_LIKE = Pattern.compile("^(eyJ[A-Za-z0-9_-]{10,}\\.|Bearer\\s+).*");
    private static final int MAX_DEPTH = 16;
    private static final int MAX_NODES = 200_000;

    private ConfigValidator() {}

    public static Result validate(JsonElement root) {
        List<String> problems = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        if (root == null || !root.isJsonObject()) {
            problems.add("Keine gültige JSON-Konfiguration.");
            return new Result(false, problems, warnings, null);
        }
        JsonObject o = root.getAsJsonObject().deepCopy();

        int version = 0;
        JsonElement v = o.get("formatVersion");
        if (v != null) {
            if (v.isJsonPrimitive() && v.getAsJsonPrimitive().isNumber()) version = v.getAsInt();
            else problems.add("formatVersion ist ungültig.");
        }
        if (version < 0) problems.add("formatVersion ist negativ.");
        if (version > ConfigProfile.CURRENT_VERSION) {
            problems.add("Config stammt aus einer neueren Version (v" + version
                    + "), unterstützt wird bis v" + ConfigProfile.CURRENT_VERSION + ".");
        }

        JsonElement name = o.get("name");
        if (name == null || !name.isJsonPrimitive() || !name.getAsJsonPrimitive().isString()) {
            warnings.add("Name fehlt – \"Import\" wird verwendet.");
            o.addProperty("name", "Import");
        } else {
            o.addProperty("name", SafeIO.sanitizeName(name.getAsString()));
        }

        JsonElement s = o.get("sections");
        if (s == null || !s.isJsonObject()) problems.add("Abschnitt \"sections\" fehlt.");

        int[] budget = {MAX_NODES};
        int[] removed = {0};
        if (!clean(o, 0, budget, removed)) problems.add("Struktur zu tief oder zu groß.");
        if (removed[0] > 0) {
            warnings.add(removed[0] + " sensible Einträge (Tokens/Zugangsdaten) wurden entfernt.");
        }
        return new Result(problems.isEmpty(), problems, warnings, o);
    }

    /** Entfernt sensible Schlüssel/Werte in-place; liefert false bei zu tiefer/großer Struktur. */
    public static boolean clean(JsonElement e, int depth, int[] budget, int[] removed) {
        if (depth > MAX_DEPTH || --budget[0] < 0) return false;
        if (e.isJsonObject()) {
            Iterator<Map.Entry<String, JsonElement>> it = e.getAsJsonObject().entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<String, JsonElement> en = it.next();
                if (isSensitiveKey(en.getKey()) || isSensitiveValue(en.getValue())) {
                    it.remove();
                    removed[0]++;
                    continue;
                }
                if (!clean(en.getValue(), depth + 1, budget, removed)) return false;
            }
        } else if (e.isJsonArray()) {
            for (JsonElement x : e.getAsJsonArray()) {
                if (!clean(x, depth + 1, budget, removed)) return false;
            }
        }
        return true;
    }

    /** Für Teil-Importe (HUD-Layouts, Themes, Waypoints). */
    public static JsonElement stripSensitive(JsonElement e) {
        JsonElement copy = e.deepCopy();
        return clean(copy, 0, new int[]{MAX_NODES}, new int[]{0}) ? copy : null;
    }

    static boolean isSensitiveKey(String key) {
        String k = key.toLowerCase(Locale.ROOT);
        return k.contains("token") || k.contains("password") || k.contains("passwd") || k.contains("secret")
                || k.contains("apikey") || k.contains("api_key") || k.contains("sessionid")
                || k.equals("session") || k.contains("authorization") || k.contains("cookie")
                || k.equals("xuid");
    }

    private static boolean isSensitiveValue(JsonElement v) {
        return v.isJsonPrimitive() && v.getAsJsonPrimitive().isString()
                && JWT_LIKE.matcher(v.getAsString()).matches();
    }
}
