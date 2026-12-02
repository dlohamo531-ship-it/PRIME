package net.primeclient.ui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import net.primeclient.config.ConfigManager;
import net.primeclient.config.ConfigProfile;

import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Config-Verwaltung: Karten (Name, letzter Speicherzeitpunkt, Vorschau, AKTIV-Markierung),
 * Suche, Rechtsklick-Kontextmenü, Neu/Import/Standard/Auto-Speichern.
 * Linksklick auf Karte = laden, Rechtsklick = Kontextmenü.
 *
 * Hinweis: Die Eingabe-Signaturen (Click, KeyInput) entsprechen den Yarn-Mappings ab 1.21.9.
 */
public final class ConfigScreen extends Screen {
    private enum Prompt { NONE, NEW, RENAME, IMPORT_FILE }

    private record Rect(int x, int y, int w, int h) {
        boolean hit(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }
    private record Btn(Rect r, String label, Runnable action) {}
    private record Card(String id, Rect r) {}
    private record MenuItem(Rect r, String label, Runnable action) {}

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");
    private static final int CARD_W = 150, CARD_H = 86, GAP = 10;

    private final ConfigManager mgr;
    private final Screen parent;
    private TextFieldWidget search, input;
    private Prompt prompt = Prompt.NONE;
    private String promptTarget;
    private int scroll;
    private String menuId, pendingDelete;
    private int menuX, menuY;
    private String status = "";
    private long statusUntil;

    private final Map<String, Float> hover = new HashMap<>();
    private final List<Btn> buttons = new ArrayList<>();
    private final List<Card> cards = new ArrayList<>();
    private final List<MenuItem> menuItems = new ArrayList<>();

    public ConfigScreen(ConfigManager mgr, Screen parent) {
        super(Text.literal("PRIME Configs"));
        this.mgr = mgr;
        this.parent = parent;
    }

    // ---------- Layout ----------
    private int pw() { return Math.min(width - 24, 660); }
    private int ph() { return Math.min(height - 24, 400); }
    private int px() { return (width - pw()) / 2; }
    private int py() { return (height - ph()) / 2; }

    @Override
    protected void init() {
        search = new TextFieldWidget(textRenderer, px() + pw() - 182, py() + 10, 170, 16, Text.literal("Suche"));
        search.setPlaceholder(Text.literal("Suchen…"));
        search.setChangedListener(s -> scroll = 0);
        addDrawableChild(search);

        input = new TextFieldWidget(textRenderer, width / 2 - 110, height / 2 - 8, 220, 18, Text.literal("Eingabe"));
        input.setMaxLength(48);
        input.setVisible(false);
        addDrawableChild(input);

        mgr.addListener(() -> { /* Liste wird bei jedem Frame neu gelesen */ });
    }

    @Override
    public void renderBackground(DrawContext ctx, int mx, int my, float delta) { /* eigener Hintergrund */ }

    // ---------- Rendering ----------
    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        TextRenderer tr = textRenderer;
        buttons.clear();
        cards.clear();
        menuItems.clear();

        ctx.fill(0, 0, width, height, c("#07050F", 0.72f));
        int px = px(), py = py(), pw = pw(), ph = ph();
        glass(ctx, new Rect(px, py, pw, ph), "#8B5CF6", 0.30f, 0.82f);

        ctx.drawText(tr, "PRIME CONFIGS", px + 14, py + 14, c("#C4B5FD", 1f), true);

        // --- Button-Zeile ---
        int bx = px + 14, by = py + 34;
        bx = button(ctx, bx, by, "+ Neu", mx, my, () -> openPrompt(Prompt.NEW, null, "Neue Config"));
        bx = button(ctx, bx, by, "Import: Zwischenablage", mx, my, this::importClipboard);
        bx = button(ctx, bx, by, "Import: Datei", mx, my, () -> openPrompt(Prompt.IMPORT_FILE, null, ""));
        bx = button(ctx, bx, by, "Standard wiederherstellen", mx, my, () -> {
            mgr.restoreDefault();
            toast("Standard-Config wiederhergestellt (Backup erstellt)");
        });
        button(ctx, bx, by, "Auto-Speichern: " + (mgr.autosaveEnabled() ? "AN" : "AUS"), mx, my,
                () -> mgr.setAutosave(!mgr.autosaveEnabled()));

        // --- Karten ---
        List<ConfigProfile> list = mgr.search(search.getText());
        int rx = px + 14, ry = py + 62, rw = pw - 28, rh = ph - 62 - 26;
        int cols = Math.max(1, (rw + GAP) / (CARD_W + GAP));
        int rows = (list.size() + cols - 1) / cols;
        int maxScroll = Math.max(0, rows * (CARD_H + GAP) - rh);
        scroll = Math.max(0, Math.min(scroll, maxScroll));

        ctx.enableScissor(rx, ry, rx + rw, ry + rh);
        for (int i = 0; i < list.size(); i++) {
            ConfigProfile p = list.get(i);
            Rect r = new Rect(rx + (i % cols) * (CARD_W + GAP), ry + (i / cols) * (CARD_H + GAP) - scroll, CARD_W, CARD_H);
            if (r.y + r.h < ry || r.y > ry + rh) continue;
            drawCard(ctx, p, r, mx, my, delta, ry, ry + rh);
            cards.add(new Card(p.id, r));
        }
        ctx.disableScissor();
        if (list.isEmpty()) ctx.drawText(tr, "Keine Configs gefunden.", rx, ry + 6, c("#8B7FB8", 1f), false);

        // --- Statusleiste ---
        if (System.currentTimeMillis() < statusUntil) ctx.drawText(tr, status, px + 14, py + ph - 16, c("#A78BFA", 1f), false);
        else ctx.drawText(tr, list.size() + " Configs  |  Rechtsklick: Menü", px + 14, py + ph - 16, c("#6D5FA0", 1f), false);

        if (menuId != null) drawMenu(ctx, mx, my);
        if (prompt != Prompt.NONE) drawPrompt(ctx);

        super.render(ctx, mx, my, delta); // Textfelder
    }

    private void drawCard(DrawContext ctx, ConfigProfile p, Rect r, int mx, int my, float delta, int clipTop, int clipBottom) {
        TextRenderer tr = textRenderer;
        boolean active = p.id.equals(mgr.activeId());
        boolean over = r.hit(mx, my) && my >= clipTop && my < clipBottom && menuId == null && prompt == Prompt.NONE;
        float h = hover.merge(p.id, over ? 1f : 0f, (old, target) -> old + (target - old) * Math.min(1f, 0.25f + delta * 0.1f));
        int lift = Math.round(h * 2);
        Rect rr = new Rect(r.x, r.y - lift, r.w, r.h);

        glass(ctx, rr, active ? "#A78BFA" : "#8B5CF6", active ? 0.95f : 0.25f + 0.45f * h, 0.55f + 0.1f * h);
        if (active) {
            ctx.fill(rr.x + 1, rr.y + 1, rr.x + rr.w - 1, rr.y + 3, c("#8B5CF6", 1f)); // Akzentleiste
            ctx.fill(rr.x + rr.w - 46, rr.y + 8, rr.x + rr.w - 8, rr.y + 20, c("#8B5CF6", 0.9f));
            ctx.drawText(tr, "AKTIV", rr.x + rr.w - 43, rr.y + 10, 0xFFFFFFFF, false);
        }

        ctx.drawText(tr, tr.trimToWidth(p.name, active ? rr.w - 62 : rr.w - 16), rr.x + 8, rr.y + 10, c("#EDE9FE", 1f), true);
        String saved = DATE.format(Instant.ofEpochMilli(p.lastSaved).atZone(ZoneId.systemDefault()));
        ctx.drawText(tr, "Gespeichert: " + saved, rr.x + 8, rr.y + 26, c("#8B7FB8", 1f), false);

        // Vorschau
        String accent = p.meta.has("accent") ? p.meta.get("accent").getAsString() : "#8B5CF6";
        String theme = p.meta.has("theme") ? p.meta.get("theme").getAsString() : "–";
        ctx.fill(rr.x + 8, rr.y + 42, rr.x + 20, rr.y + 54, c(accent, 1f));
        ctx.drawText(tr, tr.trimToWidth(theme, rr.w - 36), rr.x + 26, rr.y + 44, c("#C4B5FD", 1f), false);
        int mods = p.meta.has("modulesOn") ? p.meta.get("modulesOn").getAsInt() : 0;
        int hud = p.meta.has("hudOn") ? p.meta.get("hudOn").getAsInt() : 0;
        ctx.drawText(tr, mods + " Module  |  " + hud + " HUD", rr.x + 8, rr.y + 62, c("#8B7FB8", 1f), false);
    }

    private void drawMenu(DrawContext ctx, int mx, int my) {
        ConfigProfile p = null;
        for (ConfigProfile x : mgr.list()) if (x.id.equals(menuId)) p = x;
        if (p == null) { menuId = null; return; }
        boolean active = p.id.equals(mgr.activeId());
        String id = p.id;

        List<MenuItem> items = new ArrayList<>();
        int w = 170, ih = 16;
        List<Object[]> defs = new ArrayList<>();
        defs.add(new Object[]{"Laden", (Runnable) () -> { if (mgr.load(id)) toast("Config geladen"); }});
        if (active) defs.add(new Object[]{"Speichern", (Runnable) () -> { mgr.saveNow(); toast("Gespeichert (Backup erstellt)"); }});
        defs.add(new Object[]{"Umbenennen", (Runnable) () -> openPrompt(Prompt.RENAME, id, p0(id))});
        defs.add(new Object[]{"Duplizieren", (Runnable) () -> { mgr.duplicate(id); toast("Config dupliziert"); }});
        defs.add(new Object[]{"Code kopieren", (Runnable) () -> {
            String code = mgr.exportCode(id);
            if (code != null && client != null) { client.keyboard.setClipboard(code); toast("Share-Code in Zwischenablage"); }
        }});
        defs.add(new Object[]{"Als Datei exportieren", (Runnable) () -> {
            Path f = mgr.exportFile(id);
            toast(f != null ? "Exportiert: exports/" + f.getFileName() : "Export fehlgeschlagen");
        }});
        if (!ConfigManager.DEFAULT_ID.equals(id)) {
            boolean confirm = id.equals(pendingDelete);
            defs.add(new Object[]{confirm ? "Wirklich löschen?" : "Löschen", (Runnable) () -> {
                if (confirm) { mgr.delete(id); pendingDelete = null; toast("Config gelöscht (Backup erstellt)"); }
                else { pendingDelete = id; keepMenu = true; }
            }});
        }

        int mh = defs.size() * ih + 8;
        int x = Math.min(menuX, width - w - 4), y = Math.min(menuY, height - mh - 4);
        glass(ctx, new Rect(x, y, w, mh), "#A78BFA", 0.6f, 0.94f);
        for (int i = 0; i < defs.size(); i++) {
            Rect r = new Rect(x + 4, y + 4 + i * ih, w - 8, ih);
            if (r.hit(mx, my)) ctx.fill(r.x, r.y, r.x + r.w, r.y + r.h, c("#8B5CF6", 0.35f));
            String label = (String) defs.get(i)[0];
            boolean danger = label.contains("löschen") || label.equals("Löschen");
            ctx.drawText(textRenderer, label, r.x + 6, r.y + 4, danger ? c("#F87171", 1f) : c("#EDE9FE", 1f), false);
            items.add(new MenuItem(r, label, (Runnable) defs.get(i)[1]));
        }
        menuItems.addAll(items);
    }

    private boolean keepMenu;

    private String p0(String id) {
        for (ConfigProfile p : mgr.list()) if (p.id.equals(id)) return p.name;
        return "";
    }

    private void drawPrompt(DrawContext ctx) {
        ctx.fill(0, 0, width, height, c("#000000", 0.45f));
        int w = 260, h = prompt == Prompt.IMPORT_FILE ? 112 : 78;
        Rect r = new Rect((width - w) / 2, height / 2 - 36, w, h);
        glass(ctx, r, "#A78BFA", 0.8f, 0.96f);
        String title = switch (prompt) {
            case NEW -> "Neue Config – Name";
            case RENAME -> "Config umbenennen";
            case IMPORT_FILE -> "Import: Dateiname aus exports/";
            default -> "";
        };
        ctx.drawText(textRenderer, title, r.x + 12, r.y + 10, c("#C4B5FD", 1f), true);
        if (prompt == Prompt.IMPORT_FILE) {
            int y = r.y + 50;
            List<String> files = mgr.listExportFiles();
            for (int i = 0; i < Math.min(3, files.size()); i++, y += 11)
                ctx.drawText(textRenderer, textRenderer.trimToWidth(files.get(files.size() - 1 - i), w - 24), r.x + 12, y, c("#8B7FB8", 1f), false);
            if (files.isEmpty()) ctx.drawText(textRenderer, "(keine Dateien)", r.x + 12, y, c("#8B7FB8", 1f), false);
        }
        ctx.drawText(textRenderer, "Enter = OK   Esc = Abbrechen", r.x + 12, r.y + h - 14, c("#6D5FA0", 1f), false);
    }

    /** Glas-Panel: dunkle, transparente Fläche + violetter Rand. */
    private void glass(DrawContext ctx, Rect r, String border, float borderAlpha, float fillAlpha) {
        ctx.fill(r.x, r.y, r.x + r.w, r.y + r.h, c("#16112B", fillAlpha));
        ctx.fill(r.x, r.y, r.x + r.w, r.y + r.h / 3, c("#FFFFFF", 0.03f)); // Glanz oben
        int b = c(border, borderAlpha);
        ctx.fill(r.x, r.y, r.x + r.w, r.y + 1, b);
        ctx.fill(r.x, r.y + r.h - 1, r.x + r.w, r.y + r.h, b);
        ctx.fill(r.x, r.y, r.x + 1, r.y + r.h, b);
        ctx.fill(r.x + r.w - 1, r.y, r.x + r.w, r.y + r.h, b);
    }

    private int button(DrawContext ctx, int x, int y, String label, int mx, int my, Runnable action) {
        int w = textRenderer.getWidth(label) + 14;
        Rect r = new Rect(x, y, w, 16);
        boolean over = r.hit(mx, my) && menuId == null && prompt == Prompt.NONE;
        ctx.fill(r.x, r.y, r.x + r.w, r.y + r.h, c("#8B5CF6", over ? 0.45f : 0.22f));
        ctx.fill(r.x, r.y + r.h - 1, r.x + r.w, r.y + r.h, c("#A78BFA", over ? 0.9f : 0.4f));
        ctx.drawText(textRenderer, label, x + 7, y + 4, c("#EDE9FE", 1f), false);
        buttons.add(new Btn(r, label, action));
        return x + w + 6;
    }

    private static int c(String hex, float alpha) {
        int rgb = Integer.parseInt(hex.substring(1), 16);
        return (Math.max(0, Math.min(255, Math.round(alpha * 255))) << 24) | rgb;
    }

    // ---------- Aktionen ----------
    private void openPrompt(Prompt p, String target, String initial) {
        prompt = p;
        promptTarget = target;
        menuId = null;
        input.setVisible(true);
        input.setText(initial);
        input.setMaxLength(p == Prompt.IMPORT_FILE ? 120 : 48);
        setFocused(input);
        input.setFocused(true);
    }

    private void closePrompt() {
        prompt = Prompt.NONE;
        input.setVisible(false);
        input.setFocused(false);
        setFocused(search);
    }

    private void confirmPrompt() {
        String text = input.getText().trim();
        switch (prompt) {
            case NEW -> { if (!text.isEmpty()) { mgr.create(text, false); toast("Config erstellt"); } }
            case RENAME -> { if (!text.isEmpty() && promptTarget != null) { mgr.rename(promptTarget, text); toast("Umbenannt"); } }
            case IMPORT_FILE -> showImport(mgr.importFile(text));
            default -> { }
        }
        closePrompt();
    }

    private void importClipboard() {
        String clip = client != null ? client.keyboard.getClipboard() : "";
        showImport(mgr.importCode(clip));
    }

    private void showImport(ConfigManager.ImportResult r) {
        if (r.ok()) toast("Import erfolgreich" + (r.messages().isEmpty() ? "" : " – " + r.messages().get(0)));
        else toast("Import abgelehnt: " + (r.messages().isEmpty() ? "ungültig" : r.messages().get(0)));
    }

    private void toast(String s) {
        status = s;
        statusUntil = System.currentTimeMillis() + 4000;
    }

    // ---------- Eingaben ----------
    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        double mx = click.x(), my = click.y();
        int btn = click.button();

        if (prompt != Prompt.NONE) return super.mouseClicked(click, doubled);

        if (menuId != null) {
            for (MenuItem m : menuItems) {
                if (m.r.hit(mx, my)) {
                    keepMenu = false;
                    m.action.run();
                    if (!keepMenu) { menuId = null; pendingDelete = null; }
                    return true;
                }
            }
            menuId = null;
            pendingDelete = null;
            return true;
        }

        if (btn == 0) {
            for (Btn b : buttons) if (b.r.hit(mx, my)) { b.action.run(); return true; }
        }
        for (Card cd : cards) {
            if (!cd.r.hit(mx, my)) continue;
            if (btn == 1) { menuId = cd.id; menuX = (int) mx; menuY = (int) my; return true; }
            if (btn == 0) { if (mgr.load(cd.id)) toast("Config geladen"); return true; }
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        scroll -= (int) (v * 24);
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        int key = input.key();
        if (prompt != Prompt.NONE) {
            if (key == 256) { closePrompt(); return true; }                 // ESC
            if (key == 257 || key == 335) { confirmPrompt(); return true; } // ENTER
            return super.keyPressed(input);
        }
        if (menuId != null && key == 256) { menuId = null; pendingDelete = null; return true; }
        return super.keyPressed(input);
    }

    @Override
    public void close() {
        if (client != null) client.setScreen(parent);
    }
}
