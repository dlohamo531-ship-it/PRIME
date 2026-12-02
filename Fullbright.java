package net.primeclient.module.impl;

import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.primeclient.module.Feature;

/** Nachtsicht-Effekt nur auf deinem Client. */
public final class Fullbright extends Feature {
    public Fullbright() {
        super("fullbright", "Fullbright", Category.RENDER, "Alles hell, auch in Höhlen und nachts.");
    }

    @Override
    public void onTick() {
        var p = mc.player;
        if (p == null) return;
        StatusEffectInstance cur = p.getStatusEffect(StatusEffects.NIGHT_VISION);
        if (cur == null || cur.getDuration() < 400) {
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.NIGHT_VISION, 1200, 0, false, false));
        }
    }

    @Override
    public void onDisable() {
        if (mc.player != null) mc.player.removeStatusEffect(StatusEffects.NIGHT_VISION);
    }
}
