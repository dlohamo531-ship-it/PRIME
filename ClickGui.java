package net.primeclient.ui;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import net.primeclient.config.ConfigManager;
import net.primeclient.module.Feature;
import net.primeclient.module.ModuleManager;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;

/**
 * Hauptmenü (RightShift). Links Kategorien, Mitte Module, rechts Einstellungen.
 * Oben: Master-Schalter (alle Module AUS/AN) mit bindbarer Taste, und Zugang zu den Configs.
 * Hinweis: Die Eingabe-Signaturen (Click, KeyInput) entsprechen den Yarn-Mappings ab 1.21.9.
 */
public final class ClickGui extends Screen {
    private static final int W = 640, H = 372;
    private static final String ACCENT = "#8B5CF6", BORDER = "#2B2B33", TEXT = "#E4E4E7", MUTED = "#8B8B94";

    private record Hit(int x, int y, int w, int h, Runnable click, DoubleConsumer drag) {
        boolean hit(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final ModuleManager mm;
    private final ConfigManager cfgMgr;
    private final List<Hit> hits = new ArrayList<>();
    private Feature.Category cat = Feature.Category.COMBAT;
    private Feature selected;
    private IntConsumer listening;
    private Hit dragHit;

    public ClickGui(ModuleManager mm, ConfigManager cfgMgr) {
        super(Text.literal("PRIME"));
        this.mm = mm;
        this.cfgMgr = cfgMgr;
        selectFirst();
    }

    private void selectFirst() {
        List<Feature> l = mm.byCategory(cat);
        selected = l.isEmpty() ? null : l.get(0);
    }

    @Override public boolean shouldPause() { return false; }
    @Override public void renderBackground(DrawContext ctx, int mx, int my, float delta) { }

    // ---------- Rendering ----------
    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        hits.clear();
        TextRenderer tr = textRenderer;
        int x0 = (width - W) / 2, y0 = (height - H) / 2;

        ctx.fill(0, 0, width, height, c("#000000", 0.42f));
        ctx.fill(x0, y0, x0 + W, y0 + H, c("#111114", 0.98f));
        border(ctx, x0, y0, W, H, c(BORDER, 1f));

        // Kopfzeile
        ctx.fill(x0 + 1, y0 + 1, x0 + W - 1, y0 + 32, c("#16161A", 1f));
        ctx.fill(x0 + 1, y0 + 32, x0 + W - 1, y0 + 33, c(BORDER, 1f));
        ctx.drawText(tr, "PRIME", x0 + 14, y0 + 12, c(ACCENT, 1f), false);
        ctx.drawText(tr, "CLIENT", x0 + 14 + tr.getWidth("PRIME") + 5, y0 + 12, c(MUTED, 1f), false);

        int rx = x0 + W - 10;
        rx = headerButton(ctx, rx, y0 + 8, "Configs", 0, mx, my, () -> client.setScreen(new ConfigScreen(cfgMgr, this)));
        String keyLabel = listening != null && masterListening ? "..." : keyName(mm.masterKey());
        rx = headerButton(ctx, rx, y0 + 8, "Taste: " + keyLabel, 0, mx, my, () -> {
            masterListening = true;
            listening = k -> { mm.setMasterKey(k); masterListening = false; };
        });
        headerButton(ctx, rx, y0 + 8, mm.isSuspended() ? "ALLE MODULE: AUS" : "ALLE MODULE: AN",
                mm.isSuspended() ? 2 : 1, mx, my, () -> mm.setSuspended(!mm.isSuspended()));

        // Kategorien
        int sy = y0 + 44;
        for (Feature.Category k : Feature.Category.values()) {
            boolean sel = k == cat;
            boolean over = inside(mx, my, x0 + 8, sy, 112, 24);
            if (sel || over) ctx.fill(x0 + 8, sy, x0 + 120, sy + 24, c(ACCENT, sel ? 0.16f : 0.07f));
            if (sel) ctx.fill(x0 + 8, sy, x0 + 10, sy + 24, c(ACCENT, 1f));
            ctx.drawText(tr, k.label, x0 + 18, sy + 8, c(sel ? TEXT : MUTED, 1f), false);
            hits.add(new Hit(x0 + 8, sy, 112, 24, () -> { cat = k; selectFirst(); }, null));
            sy += 26;
        }
        ctx.fill(x0 + 126, y0 + 40, x0 + 127, y0 + H - 10, c(BORDER, 1f));

        // Module
        int lx = x0 + 134, lw = 246, ly = y0 + 44;
        for (Feature f : mm.byCategory(cat)) {
            boolean sel = f == selected;
            boolean over = inside(mx, my, lx, ly, lw, 26);
            if (sel || over) ctx.fill(lx, ly, lx + lw, ly + 26, c("#FFFFFF", sel ? 0.06f : 0.03f));
            ctx.drawText(tr, f.name, lx + 8, ly + 9, c(f.isEnabled() ? TEXT : MUTED, 1f), false);
            if (f.key() >= 0) {
                String kn = "[" + keyName(f.key()) + "]";
                ctx.drawText(tr, kn, lx + lw - 46 - tr.getWidth(kn), ly + 9, c(MUTED, 1f), false);
            }
            toggleSwitch(ctx, lx + lw - 38, ly + 8, f.isEnabled());
            hits.add(new Hit(lx + lw - 42, ly, 42, 26, f::toggle, null)); // Schalter zuerst
            hits.add(new Hit(lx, ly, lw, 26, () -> selected = f, null));
            ly += 28;
        }
        ctx.fill(x0 + 386, y0 + 40, x0 + 387, y0 + H - 10, c(BORDER, 1f));

        // Einstellungen
        int px = x0 + 396, pw = W - 396 - 12, py = y0 + 44;
        if (selected != null) {
            Feature f = selected;
            ctx.drawText(tr, f.name, px, py, c(ACCENT, 1f), false);
            ctx.drawText(tr, tr.trimToWidth(f.description, pw), px, py + 12, c(MUTED, 1f), false);
            py += 30;

            String bind = listening != null && !masterListening && listenFeature == f && listenSetting == null ? "..." : (f.key() >= 0 ? keyName(f.key()) : "keine");
            py = keyRow(ctx, px, py, pw, "Modul-Taste", bind, mx, my, () -> {
                masterListening = false; listenFeature = f; listenSetting = null;
                listening = k -> f.setKey(k);
            });
            for (Feature.Setting s : f.settings()) py = settingRow(ctx, f, s, px, py, pw, mx, my);
        }

        ctx.drawText(tr, "RightShift: Menü schließen  |  Taste im Menü anklicken zum Belegen, Esc löscht", x0 + 14, y0 + H - 14, c("#5A5A63", 1f), false);
    }

    private boolean masterListening;
    private Feature listenFeature;
    private String listenSetting;

    private int settingRow(DrawContext ctx, Feature f, Feature.Setting s, int x, int y, int w, int mx, int my) {
        TextRenderer tr = textRenderer;
        switch (s.type()) {
            case BOOL -> {
                boolean v = f.getBool(s.key());
                ctx.drawText(tr, tr.trimToWidth(s.label(), w - 40), x, y + 3, c(TEXT, 1f), false);
                toggleSwitch(ctx, x + w - 26, y + 1, v);
                hits.add(new Hit(x, y - 2, w, 20, () -> f.setBool(s.key(), !v), null));
                return y + 22;
            }
            case NUMBER -> {
                double v = f.getNum(s.key());
                ctx.drawText(tr, tr.trimToWidth(s.label(), w - 40), x, y, c(TEXT, 1f), false);
                String vs = Math.abs(v - Math.rint(v)) < 1e-9 ? String.valueOf((long) Math.rint(v)) : String.format("%.1f", v);
                ctx.drawText(tr, vs, x + w - tr.getWidth(vs), y, c(MUTED, 1f), false);
                double frac = (v - s.min()) / (s.max() - s.min());
                ctx.fill(x, y + 14, x + w, y + 17, c("#2B2B33", 1f));
                ctx.fill(x, y + 14, x + (int) (w * frac), y + 17, c(ACCENT, 1f));
                ctx.fill(x + (int) (w * frac) - 2, y + 11, x + (int) (w * frac) + 2, y + 20, c(TEXT, 1f));
                hits.add(new Hit(x, y - 2, w, 26, null, mxv -> {
                    double fr = Math.max(0, Math.min(1, (mxv - x) / w));
                    double nv = s.min() + fr * (s.max() - s.min());
                    nv = (s.max() - s.min()) <= 20 ? Math.round(nv * 10) / 10.0 : Math.round(nv);
                    f.setNum(s.key(), nv);
                }));
                return y + 28;
            }
            case MODE -> {
                String cur = s.modes()[Math.max(0, Math.min(s.modes().length - 1, f.getMode(s.key())))];
                return keyRow(ctx, x, y, w, s.label(), cur, mx, my,
                        () -> f.setNum(s.key(), (f.getMode(s.key()) + 1) % s.modes().length));
            }
            default -> { // KEY
                int k = (int) f.getNum(s.key());
                boolean active = listening != null && listenFeature == f && s.key().equals(listenSetting);
                return keyRow(ctx, x, y, w, s.label(), active ? "..." : (k >= 0 ? keyName(k) : "keine"), mx, my, () -> {
                    masterListening = false; listenFeature = f; listenSetting = s.key();
                    listening = key -> f.setNum(s.key(), key);
                });
            }
        }
    }

    private int keyRow(DrawContext ctx, int x, int y, int w, String label, String value, int mx, int my, Runnable action) {
        TextRenderer tr = textRenderer;
        int bw = Math.max(46, tr.getWidth(value) + 14);
        int bx = x + w - bw;
        ctx.drawText(tr, tr.trimToWidth(label, w - bw - 8), x, y + 4, c(TEXT, 1f), false);
        boolean over = inside(mx, my, bx, y, bw, 16);
        ctx.fill(bx, y, bx + bw, y + 16, c("#1D1D22", 1f));
        border(ctx, bx, y, bw, 16, c(over ? ACCENT : BORDER, 1f));
        ctx.drawText(tr, value, bx + (bw - tr.getWidth(value)) / 2, y + 4, c(TEXT, 1f), false);
        hits.add(new Hit(bx, y, bw, 16, action, null));
        return y + 22;
    }

    /** style: 0 normal, 1 aktiv (Akzent), 2 pausiert (rot) */
    private int headerButton(DrawContext ctx, int rightEdge, int y, String label, int style, int mx, int my, Runnable action) {
        int w = textRenderer.getWidth(label) + 16;
        int x = rightEdge - w;
        boolean over = inside(mx, my, x, y, w, 16);
        String col = style == 2 ? "#EF4444" : style == 1 ? ACCENT : BORDER;
        ctx.fill(x, y, x + w, y + 16, style == 0 ? c("#1D1D22", 1f) : c(col, over ? 0.32f : 0.2f));
        border(ctx, x, y, w, 16, c(over && style == 0 ? ACCENT : col, 1f));
        ctx.drawText(textRenderer, label, x + 8, y + 4, c(TEXT, 1f), false);
        hits.add(new Hit(x, y, w, 16, action, null));
        return x - 6;
    }

    private void toggleSwitch(DrawContext ctx, int x, int y, boolean on) {
        ctx.fill(x, y, x + 24, y + 10, c(on ? ACCENT : "#2B2B33", 1f));
        int kx = on ? x + 14 : x + 2;
        ctx.fill(kx, y + 2, kx + 8, y + 8, c(on ? "#FFFFFF" : "#8B8B94", 1f));
    }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static void border(DrawContext ctx, int x, int y, int w, int h, int col) {
        ctx.fill(x, y, x + w, y + 1, col);
        ctx.fill(x, y + h - 1, x + w, y + h, col);
        ctx.fill(x, y, x + 1, y + h, col);
        ctx.fill(x + w - 1, y, x + w, y + h, col);
    }

    private static int c(String hex, float a) {
        return (Math.max(0, Math.min(255, Math.round(a * 255))) << 24) | Integer.parseInt(hex.substring(1), 16);
    }

    public static String keyName(int key) {
        if (key < 0) return "keine";
        switch (key) {
            case GLFW.GLFW_KEY_RIGHT_SHIFT: return "RSHIFT";
            case GLFW.GLFW_KEY_LEFT_SHIFT: return "LSHIFT";
            case GLFW.GLFW_KEY_RIGHT_CONTROL: return "RCTRL";
            case GLFW.GLFW_KEY_LEFT_CONTROL: return "LCTRL";
            case GLFW.GLFW_KEY_RIGHT_ALT: return "RALT";
            case GLFW.GLFW_KEY_LEFT_ALT: return "LALT";
            case GLFW.GLFW_KEY_SPACE: return "SPACE";
            case GLFW.GLFW_KEY_TAB: return "TAB";
            case GLFW.GLFW_KEY_ENTER: return "ENTER";
            case GLFW.GLFW_KEY_INSERT: return "INSERT";
            case GLFW.GLFW_KEY_DELETE: return "DELETE";
            case GLFW.GLFW_KEY_HOME: return "HOME";
            case GLFW.GLFW_KEY_END: return "END";
            case GLFW.GLFW_KEY_PAGE_UP: return "PGUP";
            case GLFW.GLFW_KEY_PAGE_DOWN: return "PGDN";
            case GLFW.GLFW_KEY_UP: return "UP";
            case GLFW.GLFW_KEY_DOWN: return "DOWN";
            case GLFW.GLFW_KEY_LEFT: return "LEFT";
            case GLFW.GLFW_KEY_RIGHT: return "RIGHT";
            default: break;
        }
        if (key >= GLFW.GLFW_KEY_F1 && key <= GLFW.GLFW_KEY_F12) return "F" + (key - GLFW.GLFW_KEY_F1 + 1);
        String n = GLFW.glfwGetKeyName(key, 0);
        return n != null ? n.toUpperCase() : "KEY" + key;
    }

    // ---------- Eingaben ----------
    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (click.button() != 0) return super.mouseClicked(click, doubled);
        listening = null;
        masterListening = false;
        for (Hit h : hits) {
            if (!h.hit(click.x(), click.y())) continue;
            if (h.drag() != null) { dragHit = h; h.drag().accept(click.x()); }
            else if (h.click() != null) h.click().run();
            return true;
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseDragged(Click click, double offsetX, double offsetY) {
        if (dragHit != null) { dragHit.drag().accept(click.x()); return true; }
        return super.mouseDragged(click, offsetX, offsetY);
    }

    @Override
    public boolean mouseReleased(Click click) {
        dragHit = null;
        return super.mouseReleased(click);
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        int key = input.key();
        if (listening != null) {
            listening.accept(key == GLFW.GLFW_KEY_ESCAPE ? -1 : key);
            listening = null;
            masterListening = false;
            return true;
        }
        if (key == ModuleManager.OPEN_KEY) { close(); return true; }
        return super.keyPressed(input);
    }

    @Override
    public void close() { client.setScreen(null); }
}
