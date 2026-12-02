package net.primeclient.hud;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.primeclient.amethyst.AmethystFinding;
import net.primeclient.amethyst.AmethystScanner;
import net.primeclient.config.SettingsSection;

import java.util.ArrayList;
import java.util.List;

/**
 * PRIME AMETHYST. Liest sämtliche Einstellungen aus hud.elements.amethyst – der HUD-Editor
 * muss nur diese Schlüssel per hud.set(...) ändern (Position, Größe, Farbe, Schrift, Transparenz,
 * Aktivierung, Animation und die show*-Schalter). Alles wird über die Config gespeichert.
 */
public final class AmethystHudElement {
    public static final String KEY = "elements.amethyst.";

    private final SettingsSection hud;
    private final AmethystScanner scanner;
    private float fade;            // 0..1, weiche Ein-/Ausblendung
    private long lastSeenFind;

    public AmethystHudElement(SettingsSection hud, AmethystScanner scanner) {
        this.hud = hud;
        this.scanner = scanner;
    }

    /** In HudElementRegistry (Fabric API) eintragen: (ctx, tickCounter) -> element.render(ctx). */
    public void render(DrawContext ctx) {
        boolean enabled = hud.getBool(KEY + "enabled");
        String anim = hud.getString(KEY + "animation");
        fade += ((enabled ? 1f : 0f) - fade) * ("none".equals(anim) ? 1f : 0.2f);
        if (fade < 0.02f) return;

        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return;
        TextRenderer tr = mc.textRenderer;

        // ----- Zeilen aufbauen -----
        AmethystFinding last = scanner.last();
        List<String> lines = new ArrayList<>();
        lines.add("PRIME AMETHYST");
        if (hud.getBool(KEY + "showGeodes") || hud.getBool(KEY + "showClusters")) {
            StringBuilder sb = new StringBuilder();
            if (hud.getBool(KEY + "showGeodes")) sb.append("Geoden: ").append(scanner.geodeCount());
            if (hud.getBool(KEY + "showClusters")) sb.append(sb.length() > 0 ? "  |  " : "").append("Cluster: ").append(scanner.clusterCount());
            lines.add(sb.toString());
        }
        if (hud.getBool(KEY + "showLast")) {
            lines.add("Letzter Fund: " + (last == null ? "–" : last.verdict.label));
        }
        if (last != null) {
            if (hud.getBool(KEY + "showDistance")) {
                lines.add(String.format("Entfernung: %.1f m", last.distanceTo(mc.player.getX(), mc.player.getY(), mc.player.getZ())));
            }
            if (hud.getBool(KEY + "showCoords")) {
                lines.add("Koordinaten: " + last.center().getX() + " " + last.center().getY() + " " + last.center().getZ());
            }
            if (hud.getBool(KEY + "showAnalysis")) {
                lines.add("Analyse: " + last.status.label + String.format(" (%.0f%%)", last.confidence * 100));
            }
        }
        if (hud.getBool(KEY + "showNotifyStatus")) lines.add("Benachrichtigung: " + scanner.notificationStatus());

        // ----- Darstellung -----
        float baseScale = (float) hud.getDouble(KEY + "scale");
        float fontScale = (float) hud.getDouble(KEY + "fontSize") / 9f;
        float s = Math.max(0.3f, baseScale * fontScale);
        double opacity = hud.getDouble(KEY + "opacity");

        // kurzer Puls bei neuem Fund
        float pulse = 0f;
        if (last != null && "pulse".equals(anim)) {
            if (last.foundAt != lastSeenFind) lastSeenFind = last.foundAt;
            long age = System.currentTimeMillis() - last.foundAt;
            if (age < 1500) pulse = (float) (1.0 - age / 1500.0) * (0.5f + 0.5f * (float) Math.sin(age / 90.0));
        }
        float a = (float) (opacity * fade);

        int w = 0;
        for (String l : lines) w = Math.max(w, tr.getWidth(l));
        int lineH = tr.fontHeight + 2;
        int pad = 5;
        int boxW = w + pad * 2, boxH = lines.size() * lineH + pad * 2 - 2;

        int accent = argb(hud.getString(KEY + "color"), Math.min(1f, a + pulse * 0.4f));
        int glass = argb("#14102A", a * 0.72f);                  // dunkles Glas
        int borderC = argb(hud.getString(KEY + "color"), a * 0.55f);

        ctx.getMatrices().pushMatrix();
        ctx.getMatrices().translate((float) hud.getDouble(KEY + "x"), (float) hud.getDouble(KEY + "y"));
        ctx.getMatrices().scale(s, s);

        ctx.fill(0, 0, boxW, boxH, glass);
        // 1px Rand + Akzentleiste links
        ctx.fill(0, 0, boxW, 1, borderC);
        ctx.fill(0, boxH - 1, boxW, boxH, borderC);
        ctx.fill(0, 0, 1, boxH, borderC);
        ctx.fill(boxW - 1, 0, boxW, boxH, borderC);
        ctx.fill(0, 0, 2, boxH, accent);

        int y = pad;
        for (int i = 0; i < lines.size(); i++) {
            int color = i == 0 ? accent : argb("#EDE9FE", Math.min(1f, a + 0.1f));
            ctx.drawText(tr, lines.get(i), pad + 2, y, color, true);
            y += lineH;
        }
        ctx.getMatrices().popMatrix();
    }

    /** "#RRGGBB" + Alpha (0..1) -> ARGB. Ungültige Farben fallen auf Violett zurück. */
    public static int argb(String hex, float alpha) {
        int rgb = 0x8B5CF6;
        try {
            if (hex != null && hex.matches("#[0-9A-Fa-f]{6}")) rgb = Integer.parseInt(hex.substring(1), 16);
        } catch (NumberFormatException ignored) { }
        int a = Math.max(4, Math.min(255, Math.round(alpha * 255f)));
        return (a << 24) | rgb;
    }
}
