package net.primeclient.module;

import com.google.gson.JsonElement;
import net.minecraft.client.MinecraftClient;
import net.primeclient.config.SettingsSection;

import java.util.ArrayList;
import java.util.List;

/**
 * Basisklasse für jedes Modul. Alle Zustände (An/Aus, Taste, Einstellungen) liegen in der
 * "modules"-Section und werden damit automatisch von den Configs gespeichert.
 */
public abstract class Feature {
    public enum Category {
        COMBAT("Combat"), MOVEMENT("Movement"), RENDER("Render"), WORLD("World");
        public final String label;
        Category(String label) { this.label = label; }
    }

    public enum Type { BOOL, NUMBER, MODE, KEY }

    public record Setting(String key, String label, Type type, double min, double max, double def, String[] modes) {}

    public final String id, name, description;
    public final Category category;
    protected final MinecraftClient mc = MinecraftClient.getInstance();
    private final List<Setting> settings = new ArrayList<>();
    private SettingsSection cfg;
    boolean wasActive;

    protected Feature(String id, String name, Category category, String description) {
        this.id = id;
        this.name = name;
        this.category = category;
        this.description = description;
    }

    void bind(SettingsSection cfg) { this.cfg = cfg; }

    public List<Setting> settings() { return settings; }

    protected void bool(String key, String label, boolean def) {
        settings.add(new Setting(key, label, Type.BOOL, 0, 1, def ? 1 : 0, null));
    }

    protected void number(String key, String label, double min, double max, double def) {
        settings.add(new Setting(key, label, Type.NUMBER, min, max, def, null));
    }

    protected void mode(String key, String label, String... modes) {
        settings.add(new Setting(key, label, Type.MODE, 0, modes.length - 1, 0, modes));
    }

    protected void keySetting(String key, String label) {
        settings.add(new Setting(key, label, Type.KEY, -1, 400, -1, null));
    }

    // ---------- Zustand (liegt in der Config) ----------
    public boolean isEnabled() { return cfg != null && cfg.getBool("toggles." + id); }
    public void setEnabled(boolean b) { cfg.setBool("toggles." + id, b); }
    public void toggle() { setEnabled(!isEnabled()); }

    public int key() {
        JsonElement e = cfg.get("keybinds." + id);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber() ? e.getAsInt() : -1;
    }

    public void setKey(int k) { cfg.setNumber("keybinds." + id, k); }

    private String path(String key) { return "settings." + id + "." + key; }

    private Setting find(String key) {
        for (Setting s : settings) if (s.key().equals(key)) return s;
        throw new IllegalArgumentException("Unbekannte Einstellung: " + key);
    }

    public double getNum(String key) {
        Setting s = find(key);
        JsonElement e = cfg.get(path(key));
        if (e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber()) {
            return Math.max(s.min(), Math.min(s.max(), e.getAsDouble()));
        }
        return s.def();
    }

    public boolean getBool(String key) {
        Setting s = find(key);
        JsonElement e = cfg.get(path(key));
        if (e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean()) return e.getAsBoolean();
        return s.def() > 0.5;
    }

    public int getMode(String key) { return (int) Math.round(getNum(key)); }

    public void setNum(String key, double v) { find(key); cfg.setNumber(path(key), v); }
    public void setBool(String key, boolean v) { find(key); cfg.setBool(path(key), v); }

    // ---------- Hooks ----------
    public void onEnable() {}
    public void onDisable() {}
    public void onTick() {}
    /** Wird aufgerufen, wenn eine KEY-Einstellung gedrückt wird (nur bei aktivem Modul). */
    public void onKey(String settingKey) {}
}
