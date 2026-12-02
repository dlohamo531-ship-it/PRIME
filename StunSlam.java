package net.primeclient.module.impl;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;
import net.primeclient.module.Feature;
import net.primeclient.module.Inv;

/** Axt trifft einen blockenden Spieler, danach folgt automatisch der Mace-Schlag. */
public final class StunSlam extends Feature {
    private int stage;
    private int prev = -1;
    private LivingEntity target;

    public StunSlam() {
        super("stunslam", "StunSlam", Category.COMBAT, "Axt-Treffer auf Schild, danach sofort Mace.");
        bool("autoAttack", "Mace-Schlag automatisch", true);
    }

    @Override
    public void onTick() {
        var p = mc.player;
        if (p == null || mc.interactionManager == null) return;
        switch (stage) {
            case 2 -> {
                if (prev >= 0) Inv.select(prev);
                prev = -1;
                stage = 0;
            }
            case 1 -> {
                int m = Inv.hotbar(Inv::isMace);
                if (m >= 0 && target != null && target.isAlive()) {
                    prev = Inv.selected();
                    Inv.select(m);
                    if (getBool("autoAttack")) {
                        mc.interactionManager.attackEntity(p, target);
                        p.swingHand(Hand.MAIN_HAND);
                    }
                    stage = 2;
                } else {
                    stage = 0;
                }
            }
            default -> {
                if (!mc.options.attackKey.isPressed() || !Inv.isAxe(p.getMainHandStack())) return;
                if (mc.crosshairTarget instanceof EntityHitResult hit && hit.getEntity() instanceof PlayerEntity pl && pl.isBlocking()) {
                    target = pl;
                    stage = 1;
                }
            }
        }
    }

    @Override
    public void onDisable() { stage = 0; prev = -1; target = null; }
}
