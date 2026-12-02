package net.primeclient.module;

import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import net.primeclient.config.SettingsSection;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

/** Verwaltet Module, Tastenbelegung, RightShift-Menü und den Master-Schalter (alles AUS / wieder AN). */
public final class ModuleManager {
    private static final Logger LOG = LoggerFactory.getLogger("PrimeClient/Modules");
    public static final int OPEN_KEY = GLFW.GLFW_KEY_RIGHT_SHIFT;
    private static final int DEFAULT_MASTER_KEY = GLFW.GLFW_KEY_END;

    private final MinecraftClient mc = MinecraftClient.getInstance();
    private final SettingsSection cfg;
    private final Runnable openGui;
    private final List<Feature> features = new ArrayList<>();
    private final Map<Integer, Boolean> down = new HashMap<>();
    private volatile boolean suspended;

    public ModuleManager(SettingsSection modulesCfg, Runnable openGui) {
        this.cfg = modulesCfg;
        this.openGui = openGui;
    }

    public void register(Feature f) {
        f.bind(cfg);
        features.add(f);
    }

    public List<Feature> all() { return features; }

    public List<Feature> byCategory(Feature.Category c) {
        return features.stream().filter(f -> f.category == c).toList();
    }

    // ---------- Master-Schalter ----------
    public boolean isSuspended() { return suspended; }

    /** true = alle Module pausiert. Die einzelnen An/Aus-Zustände in der Config bleiben unverändert. */
    public void setSuspended(boolean v) {
        suspended = v;
        if (mc.player != null) {
            mc.player.sendMessage(Text.literal("[PRIME] Alle Module " + (v ? "AUS" : "AN")), true);
        }
    }

    public int masterKey() {
        var e = cfg.get("settings.master.key");
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber() ? e.getAsInt() : DEFAULT_MASTER_KEY;
    }

    public void setMasterKey(int key) { cfg.setNumber("settings.master.key", key); }

    // ---------- Tick (START_CLIENT_TICK: Slot-Wechsel passiert VOR der Eingabeverarbeitung) ----------
    public void tick() {
        if (mc.player == null || mc.world == null) {
            for (Feature f : features) f.wasActive = false; // kein onDisable, es gibt keinen Spieler mehr
            return;
        }
        handleKeys();
        for (Feature f : features) {
            boolean active = !suspended && f.isEnabled();
            try {
                if (active && !f.wasActive) { f.wasActive = true; f.onEnable(); }
                else if (!active && f.wasActive) { f.wasActive = false; f.onDisable(); }
                if (active) f.onTick();
            } catch (Throwable t) {
                LOG.error("Modul {} abgestürzt und wurde deaktiviert", f.id, t);
                f.wasActive = false;
                try { f.setEnabled(false); } catch (Throwable ignored) { }
            }
        }
    }

    private boolean pressed(int key) {
        return key >= 0 && GLFW.glfwGetKey(mc.getWindow().getHandle(), key) == GLFW.GLFW_PRESS;
    }

    private void handleKeys() {
        boolean allowed = mc.currentScreen == null;

        edge(OPEN_KEY, allowed, openGui);
        edge(masterKey(), allowed, () -> setSuspended(!suspended));

        for (Feature f : features) {
            if (f.key() >= 0) edge(f.key(), allowed, f::toggle);
            if (suspended || !f.isEnabled()) continue;
            for (Feature.Setting s : f.settings()) {
                if (s.type() != Feature.Type.KEY) continue;
                int k = (int) f.getNum(s.key());
                if (k >= 0) edge(k, allowed, () -> f.onKey(s.key()));
            }
        }
    }

    private void edge(int key, boolean allowed, Runnable action) {
        if (key < 0) return;
        boolean now = pressed(key);
        boolean was = down.getOrDefault(key, false);
        down.put(key, now);
        if (now && !was && allowed) action.run();
    }
}
