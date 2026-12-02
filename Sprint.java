package net.primeclient.module.impl;

import net.primeclient.module.Feature;

public final class Sprint extends Feature {
    public Sprint() {
        super("sprint", "Sprint", Category.MOVEMENT, "Sprintet automatisch beim Vorwärtslaufen.");
    }

    @Override
    public void onTick() {
        var p = mc.player;
        if (p == null) return;
        if (mc.options.forwardKey.isPressed() && !p.isSneaking() && !p.horizontalCollision
                && p.getHungerManager().getFoodLevel() > 6) {
            p.setSprinting(true);
        }
    }
}
