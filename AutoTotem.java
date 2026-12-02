package net.primeclient.module.impl;

import net.primeclient.module.Feature;
import net.primeclient.module.Inv;

/** Hält einen Totem in der Zweithand. */
public final class AutoTotem extends Feature {
    private int cooldown;

    public AutoTotem() {
        super("autototem", "AutoTotem", Category.COMBAT, "Legt automatisch einen Totem in die Zweithand.");
        number("delay", "Verzögerung (Ticks)", 0, 10, 1);
    }

    @Override
    public void onTick() {
        var p = mc.player;
        if (p == null || mc.interactionManager == null || mc.currentScreen != null) return;
        if (cooldown > 0) { cooldown--; return; }
        if (Inv.isTotem(p.getOffHandStack())) return;
        int slot = Inv.screenSlot(Inv::isTotem);
        if (slot < 0) return;
        Inv.click(slot);
        Inv.click(45); // Zweithand
        Inv.click(slot);
        cooldown = (int) getNum("delay");
    }
}
