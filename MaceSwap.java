package net.primeclient.module.impl;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.hit.EntityHitResult;
import net.primeclient.module.Feature;
import net.primeclient.module.Inv;

/** Wechselt beim Angriff im Fall automatisch auf die Mace und danach zurück. */
public final class MaceSwap extends Feature {
    private int prev = -1;
    private int ticks;

    public MaceSwap() {
        super("maceswap", "MaceSwap", Category.COMBAT, "Wechselt beim Schlagen im Fall kurz auf die Mace.");
        bool("swapBack", "Zurückwechseln", true);
        bool("onlyPlayers", "Nur Spieler", false);
        number("minFall", "Mindest-Fallstrecke", 0, 10, 1.5);
    }

    @Override
    public void onTick() {
        var p = mc.player;
        if (p == null) return;
        if (prev >= 0) {
            if (++ticks >= 1) {
                if (getBool("swapBack")) Inv.select(prev);
                prev = -1;
            }
            return;
        }
        if (!mc.options.attackKey.isPressed()) return;
        if (!(mc.crosshairTarget instanceof EntityHitResult hit) || !(hit.getEntity() instanceof LivingEntity target)) return;
        if (getBool("onlyPlayers") && !(target instanceof PlayerEntity)) return;
        if (p.fallDistance < getNum("minFall")) return;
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
