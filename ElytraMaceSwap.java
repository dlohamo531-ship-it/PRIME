package net.primeclient.module.impl;

import net.minecraft.entity.LivingEntity;
import net.minecraft.util.hit.EntityHitResult;
import net.primeclient.module.Feature;
import net.primeclient.module.Inv;

/** Elytra-Sturzflug: Mace beim Treffer, danach automatisch Brustplatte. Dazu eine Taste für Elytra<->Brustplatte. */
public final class ElytraMaceSwap extends Feature {
    private int prev = -1;
    private int ticks;

    public ElytraMaceSwap() {
        super("elytramaceswap", "ElytraMaceSwap", Category.COMBAT, "Elytra-Sturzflug mit Mace und Brustplatten-Swap.");
        keySetting("swapKey", "Taste: Elytra/Brustplatte tauschen");
        bool("autoMace", "Mace beim Gleiten", true);
        bool("autoChest", "Nach Treffer Brustplatte anlegen", true);
        number("range", "Reichweite", 2, 6, 4);
    }

    @Override
    public void onKey(String settingKey) {
        if ("swapKey".equals(settingKey) && mc.player != null) Inv.swapChest();
    }

    @Override
    public void onTick() {
        var p = mc.player;
        if (p == null) return;
        if (prev >= 0) {
            if (++ticks >= 1) {
                Inv.select(prev);
                prev = -1;
                if (getBool("autoChest") && Inv.isElytra(Inv.chest())) Inv.swapChest();
            }
            return;
        }
        if (!getBool("autoMace") || !p.isGliding()) return;
        if (!mc.options.attackKey.isPressed()) return;
        if (!(mc.crosshairTarget instanceof EntityHitResult hit) || !(hit.getEntity() instanceof LivingEntity target)) return;
        if (p.distanceTo(target) > getNum("range")) return;
        if (Inv.isMace(p.getMainHandStack())) return;
        int m = Inv.hotbar(Inv::isMace);
        if (m < 0) return;
        prev = Inv.selected();
        ticks = 0;
        Inv.select(m);
    }

    @Override
    public void onDisable() { prev = -1; }
}
