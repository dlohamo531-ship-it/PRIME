package net.primeclient.config;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/**
 * Definiert alle Einstellungsbereiche samt Defaults. Bestehende Module lesen/schreiben ihre
 * Werte über diese Sections (z.B. spawner.getInt("range"), hud.setBool("elements.amethyst.enabled", true)).
 * Neue Module: Defaults hier ergänzen oder eine eigene SettingsSection registrieren.
 */
public final class PrimeSections {
    public final SettingsSection gui, hud, modules, primeChunk, spawnerAlert, amethyst;

    public PrimeSections(ConfigManager mgr) {
        Runnable save = mgr::requestAutosave;

        gui = new SettingsSection("gui", guiDefaults())
                .range("opacity", 0, 1).range("speed", 0.1, 4).range("scale", 0.5, 3)
                .range("width", 200, 1600).range("height", 150, 1200).range("x", -1, 8192).range("y", -1, 8192)
                .open("colors", "categories.collapsed").onChange(save);

        hud = new SettingsSection("hud", hudDefaults())
                .range("opacity", 0, 1).range("scale", 0.5, 4).range("fontSize", 6, 32)
                .range("x", 0, 8192).range("y", 0, 8192).range("width", 40, 800).range("height", 10, 600)
                .open("elements").onChange(save);

        modules = new SettingsSection("modules", moduleDefaults())
                .range("volume", 0, 1).range("range", 1, 512).range("opacity", 0, 1)
                .open("toggles", "settings", "keybinds", "ranges", "esp.colors", "scanner").onChange(save);

        primeChunk = new SettingsSection("primechunk", primeChunkDefaults())
                .range("rangeChunks", 1, 32).range("perTick", 1, 16).range("minScore", 0, 100)
                .range("historyLimit", 10, 2000).onChange(save);

        spawnerAlert = new SettingsSection("spawneralert", spawnerDefaults())
                .range("range", 4, 256).range("volume", 0, 1).range("pitch", 0.5, 2)
                .range("cooldownSeconds", 0, 600).range("opacity", 0, 1).onChange(save);

        amethyst = new SettingsSection("amethyst", amethystDefaults())
                .range("scanRangeChunks", 1, 32).range("scanChunksPerTick", 1, 8)
                .range("volume", 0, 1).range("cooldownSeconds", 0, 600).onChange(save);

        for (SettingsSection s : new SettingsSection[]{gui, hud, modules, primeChunk, spawnerAlert, amethyst}) {
            mgr.register(s);
        }
    }

    // ---------------- Defaults ----------------

    private static JsonObject guiDefaults() {
        JsonObject o = new JsonObject();
        o.addProperty("theme", "prime_dark");
        o.addProperty("accent", "#8B5CF6");
        JsonObject colors = new JsonObject();
        colors.addProperty("background", "#0E0B1A");
        colors.addProperty("surface", "#1A1530");
        colors.addProperty("text", "#EDE9FE");
        colors.addProperty("accentSoft", "#A78BFA");
        o.add("colors", colors);
        JsonObject anim = new JsonObject();
        anim.addProperty("enabled", true);
        anim.addProperty("speed", 1.0);
        anim.addProperty("blur", true);
        o.add("animations", anim);
        JsonObject menu = new JsonObject();
        menu.addProperty("x", -1);          // -1 = zentriert
        menu.addProperty("y", -1);
        menu.addProperty("width", 520);
        menu.addProperty("height", 340);
        menu.addProperty("opacity", 0.78);  // Transparenz
        menu.addProperty("scale", 1.0);
        o.add("menu", menu);
        JsonObject cats = new JsonObject();
        JsonArray order = new JsonArray();
        for (String c : new String[]{"Combat", "Render", "World", "Misc", "HUD", "Configs"}) order.add(c);
        cats.add("order", order);
        cats.add("collapsed", new JsonObject());
        o.add("categories", cats);
        return o;
    }

    private static JsonObject hudElement(boolean enabled, int x, int y) {
        JsonObject e = new JsonObject();
        e.addProperty("enabled", enabled);
        e.addProperty("x", x);
        e.addProperty("y", y);
        e.addProperty("scale", 1.0);
        e.addProperty("fontSize", 9);
        e.addProperty("color", "#C4B5FD");
        e.addProperty("opacity", 0.85);
        e.addProperty("animation", "fade"); // none | fade | pulse
        return e;
    }

    private static JsonObject hudDefaults() {
        JsonObject o = new JsonObject();
        JsonObject els = new JsonObject();
        JsonObject am = hudElement(true, 8, 80);
        // PRIME AMETHYST: alle Anzeige-Optionen sind im HUD-Editor schaltbar
        am.addProperty("showGeodes", true);
        am.addProperty("showClusters", true);
        am.addProperty("showLast", true);
        am.addProperty("showDistance", true);
        am.addProperty("showCoords", true);
        am.addProperty("showNotifyStatus", true);
        am.addProperty("showAnalysis", true);
        els.add("amethyst", am);
        els.add("spawner_alert", hudElement(true, 8, 150));
        els.add("chunk_scanner", hudElement(true, 8, 200));
        o.add("elements", els);
        o.addProperty("snapToGrid", true);
        return o;
    }

    private static JsonObject moduleDefaults() {
        JsonObject o = new JsonObject();
        JsonObject t = new JsonObject();
        for (String m : new String[]{"esp", "spawner_alert", "prime_chunk", "prime_amethyst"}) t.addProperty(m, m.equals("prime_amethyst"));
        o.add("toggles", t);
        JsonObject st = new JsonObject();
        JsonObject master = new JsonObject();
        master.addProperty("key", 269); // END: Master-Schalter alle Module AUS/AN
        st.add("master", master);
        o.add("settings", st);
        o.add("keybinds", new JsonObject());
        o.add("ranges", new JsonObject());
        JsonObject snd = new JsonObject();
        snd.addProperty("enabled", true);
        snd.addProperty("volume", 0.6);
        o.add("sounds", snd);
        JsonObject esp = new JsonObject();
        JsonObject colors = new JsonObject();
        colors.addProperty("spawner", "#F43F5E");
        colors.addProperty("amethyst", "#C084FC");
        esp.add("colors", colors);
        o.add("esp", esp);
        o.add("scanner", new JsonObject());
        return o;
    }

    private static JsonObject primeChunkDefaults() {
        JsonObject o = new JsonObject();
        JsonObject scan = new JsonObject();
        scan.addProperty("rangeChunks", 8);
        scan.addProperty("perTick", 2);
        scan.addProperty("autoStart", true);
        o.add("scan", scan);
        JsonObject crit = new JsonObject();
        for (String k : new String[]{"redstone", "spawners", "amethyst", "structures", "blockPatterns"}) crit.addProperty(k, true);
        crit.addProperty("minScore", 3);
        o.add("criteria", crit);
        o.add("markedChunks", new JsonArray());  // [{x,z,label}]
        o.add("waypoints", new JsonArray());     // [{name,x,y,z,dim}]
        o.add("history", new JsonArray());       // Scanner-Verlauf
        o.addProperty("historyLimit", 500);
        return o;
    }

    private static JsonObject spawnerDefaults() {
        JsonObject o = new JsonObject();
        o.addProperty("range", 48);
        JsonObject sound = new JsonObject();
        sound.addProperty("enabled", true);
        sound.addProperty("id", "entity.experience_orb.pickup");
        sound.addProperty("volume", 0.7);
        sound.addProperty("pitch", 1.0);
        o.add("sound", sound);
        o.addProperty("cooldownSeconds", 10);
        JsonObject esp = new JsonObject();
        esp.addProperty("enabled", true);
        esp.addProperty("color", "#F43F5E");
        esp.addProperty("opacity", 0.6);
        esp.addProperty("throughWalls", true);
        o.add("esp", esp);
        JsonObject notify = new JsonObject();
        notify.addProperty("format", "[PRIME] Spawner {type} @ {x} {y} {z} ({dist}m)");
        notify.addProperty("chat", true);
        notify.addProperty("toast", true);
        notify.addProperty("hud", true);
        o.add("notify", notify);
        return o;
    }

    private static JsonObject amethystDefaults() {
        JsonObject o = new JsonObject();
        o.addProperty("enabled", true);
        o.addProperty("scanRangeChunks", 6);
        o.addProperty("scanChunksPerTick", 2);
        JsonObject d = new JsonObject();
        for (String k : new String[]{"block", "budding", "smallBud", "mediumBud", "largeBud", "cluster"}) d.addProperty(k, true);
        o.add("detect", d);
        JsonObject n = new JsonObject();
        n.addProperty("enabled", true);
        n.addProperty("chat", true);
        n.addProperty("sound", true);
        n.addProperty("volume", 0.5);
        n.addProperty("cooldownSeconds", 15);
        o.add("notify", n);
        JsonObject esp = new JsonObject();
        esp.addProperty("enabled", false);
        esp.addProperty("color", "#C084FC");
        o.add("esp", esp);
        return o;
    }
}
